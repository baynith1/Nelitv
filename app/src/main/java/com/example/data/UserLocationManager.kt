package com.example.data

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Geocoder
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.telephony.TelephonyManager
import androidx.core.content.ContextCompat
import com.example.model.MediaContent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.Locale

data class UserRegionInfo(
    val countryCode: String = "US",
    val countryName: String = "United States",
    val isSwahiliRegion: Boolean = false,
    val isTanzania: Boolean = false,
    val source: String = "locale",
    val hasLocationPermission: Boolean = false
)

/**
 * Location-aware regional personalization manager for NeliPlay:
 * - Uses least-privilege ACCESS_COARSE_LOCATION + Geocoder when granted to determine user country.
 * - Uses zero-permission Telephony network/SIM country ISO, Cloudflare Edge GeoIP (`loc=XX`),
 *   TimeZone (`Africa/Dar_es_Salaam` -> TZ), and device Locale so Phones, Wi-Fi Tablets, and Android TV
 *   all resolve the user's real country accurately without requiring any dangerous permissions.
 * - Enforces regional content rules:
 *   * Azam TV channels are strictly Tanzania (TZ) ONLY and hidden in all other countries.
 *   * Swahili narrated content is shown ONLY for Tanzania (TZ) and Kenya (KE).
 *   * Users in other countries see movies matching their country first.
 */
object UserLocationManager {

    private const val PREFS_NAME = "neli_user_region_prefs"
    private const val KEY_COUNTRY_CODE = "country_code"
    private const val KEY_COUNTRY_NAME = "country_name"
    private const val KEY_SOURCE = "country_source"
    private const val KEY_GEOIP_RESOLVED_AT = "geoip_resolved_at_ms"

    private val swahiliAllowedCountryCodes = setOf("TZ", "KE")

    private val countryAliases: Map<String, Set<String>> = mapOf(
        "US" to setOf("united states", "united states of america", "usa", "u.s.a", "u.s.", "us", "america", "hollywood", "美国", "欧美"),
        "GB" to setOf("united kingdom", "uk", "u.k.", "great britain", "britain", "england", "scotland", "英国"),
        "CA" to setOf("canada", "加拿大"),
        "AU" to setOf("australia", "澳大利亚", "澳洲"),
        "NZ" to setOf("new zealand", "新西兰"),
        "TZ" to setOf("tanzania", "united republic of tanzania", "bongo", "swahili"),
        "KE" to setOf("kenya", "swahili"),
        "NG" to setOf("nigeria", "nollywood"),
        "ZA" to setOf("south africa"),
        "IN" to setOf("india", "bollywood", "印度"),
        "KR" to setOf("south korea", "korea", "republic of korea", "韩国"),
        "JP" to setOf("japan", "日本"),
        "CN" to setOf("china", "mainland china", "中国", "大陆", "内地", "中国大陆"),
        "HK" to setOf("hong kong", "香港", "中国香港"),
        "TW" to setOf("taiwan", "台湾", "中国台湾"),
        "FR" to setOf("france", "法国"),
        "DE" to setOf("germany", "德国"),
        "ES" to setOf("spain", "西班牙"),
        "IT" to setOf("italy", "意大利"),
        "MX" to setOf("mexico", "墨西哥"),
        "BR" to setOf("brazil", "巴西"),
        "TH" to setOf("thailand", "泰国"),
        "TR" to setOf("turkey", "türkiye", "土耳其"),
        "RU" to setOf("russia", "russian federation", "俄罗斯"),
        "ID" to setOf("indonesia", "印度尼西亚"),
        "PH" to setOf("philippines", "菲律宾")
    )

    private val countryNames: Map<String, String> = mapOf(
        "US" to "United States",
        "GB" to "United Kingdom",
        "CA" to "Canada",
        "AU" to "Australia",
        "NZ" to "New Zealand",
        "TZ" to "Tanzania",
        "KE" to "Kenya",
        "NG" to "Nigeria",
        "ZA" to "South Africa",
        "IN" to "India",
        "KR" to "South Korea",
        "JP" to "Japan",
        "CN" to "China",
        "HK" to "Hong Kong",
        "TW" to "Taiwan",
        "FR" to "France",
        "DE" to "Germany",
        "ES" to "Spain",
        "IT" to "Italy",
        "MX" to "Mexico",
        "BR" to "Brazil",
        "TH" to "Thailand",
        "TR" to "Turkey",
        "RU" to "Russia",
        "ID" to "Indonesia",
        "PH" to "Philippines"
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _regionInfo = MutableStateFlow(
        buildRegionInfo(resolveInstantFallbackCountryCode(), "initial", hasPermission = false)
    )
    val regionInfo: StateFlow<UserRegionInfo> = _regionInfo.asStateFlow()

    @Volatile
    private var initialized = false

    fun isTanzaniaUserNow(): Boolean = _regionInfo.value.isTanzania

    fun initialize(context: Context) {
        val appContext = context.applicationContext
        val hasPerm = hasCoarseLocationPermission(appContext)
        if (!initialized) {
            initialized = true
            runCatching {
                val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                val cachedCode = prefs.getString(KEY_COUNTRY_CODE, "").orEmpty().trim().uppercase(Locale.US)
                val cachedSource = prefs.getString(KEY_SOURCE, "cache").orEmpty().ifBlank { "cache" }
                if (cachedCode.length == 2) {
                    applyResolvedRegion(buildRegionInfo(cachedCode, cachedSource, hasPerm))
                } else {
                    val telephonyNow = resolveCountryViaTelephony(appContext)
                    if (telephonyNow != null) {
                        applyResolvedRegion(buildRegionInfo(telephonyNow, "network", hasPerm))
                    }
                }
            }
        }
        refreshLocation(appContext)
    }

    /**
     * Runs during Splash Screen with a strict short timeout so TZ vs non-TZ country (including Azam TV
     * channel visibility on Android TV & Wi-Fi tablets) is resolved accurately before Home renders.
     */
    fun resolveRegionSyncForSplash(context: Context) {
        val appContext = context.applicationContext
        val hasPerm = hasCoarseLocationPermission(appContext)
        if (!initialized) {
            initialize(appContext)
        }
        val (resolvedCode, resolvedSource) = resolveCountryCodeInternal(appContext, hasPerm, allowNetworkGeoIp = true)
        val info = buildRegionInfo(resolvedCode, resolvedSource, hasPerm)
        applyResolvedRegion(info)
        persistRegion(appContext, info)
    }

    fun hasCoarseLocationPermission(context: Context): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun refreshLocation(context: Context) {
        val appContext = context.applicationContext
        val hasPerm = hasCoarseLocationPermission(appContext)
        scope.launch {
            val (resolvedCode, resolvedSource) = resolveCountryCodeInternal(appContext, hasPerm, allowNetworkGeoIp = true)
            val info = buildRegionInfo(resolvedCode, resolvedSource, hasPerm)
            applyResolvedRegion(info)
            persistRegion(appContext, info)
        }
    }

    private fun applyResolvedRegion(info: UserRegionInfo) {
        val previousTz = _regionInfo.value.isTanzania
        val previousCode = _regionInfo.value.countryCode
        _regionInfo.value = info
        if (previousTz != info.isTanzania || previousCode != info.countryCode) {
            runCatching { ChannelRepository.refreshLiveChannels() }
        }
    }

    @androidx.annotation.VisibleForTesting
    fun setRegionForTesting(countryCode: String) {
        applyResolvedRegion(buildRegionInfo(countryCode, "test", hasPermission = false))
    }

    private fun resolveCountryCodeInternal(
        context: Context,
        hasLocationPermission: Boolean,
        allowNetworkGeoIp: Boolean = true
    ): Pair<String, String> {
        // 1. Live GPS/Network Geocoder if permission is granted
        if (hasLocationPermission) {
            val geoCountry = resolveCountryViaCoarseLocation(context)
            if (geoCountry != null && geoCountry.length == 2) {
                return geoCountry to "location"
            }
        }
        // 2. Live cellular network ISO (zero-permission, reflects current country tower)
        val telephonyNet = resolveCountryViaTelephonyNetwork(context)
        if (telephonyNet != null && telephonyNet.length == 2) {
            return telephonyNet to "network"
        }
        // 3. Authoritative zero-permission Cloudflare Edge GeoIP (works on Android TV, Wi-Fi tablets & phones)
        if (allowNetworkGeoIp) {
            val ipCountry = resolveCountryViaCloudflareGeoIp(context)
            if (ipCountry != null && ipCountry.length == 2) {
                return ipCountry to "geoip"
            }
        }
        // 4. SIM country ISO
        val telephonySim = resolveCountryViaTelephonySim(context)
        if (telephonySim != null && telephonySim.length == 2) {
            return telephonySim to "sim"
        }
        // 5. Cached country from previous online GeoIP/location check (survives offline launches)
        val cachedPrefs = runCatching {
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getString(KEY_COUNTRY_CODE, "")
                .orEmpty()
                .trim()
                .uppercase(Locale.US)
        }.getOrDefault("")
        if (cachedPrefs.length == 2 && cachedPrefs.all { it in 'A'..'Z' }) {
            return cachedPrefs to "cache"
        }
        // 6. TimeZone + Locale fallback
        return resolveInstantFallbackCountryCode() to "timezone_locale"
    }

    private fun resolveCountryViaCloudflareGeoIp(context: Context): String? {
        // Reuse recent GeoIP result within 6 hours to avoid redundant requests
        val prefs = runCatching { context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE) }.getOrNull()
        val lastResolvedMs = prefs?.getLong(KEY_GEOIP_RESOLVED_AT, 0L) ?: 0L
        val lastSource = prefs?.getString(KEY_SOURCE, "").orEmpty()
        val lastCode = prefs?.getString(KEY_COUNTRY_CODE, "").orEmpty().trim().uppercase(Locale.US)
        if (lastSource == "geoip" && lastCode.length == 2 && (System.currentTimeMillis() - lastResolvedMs) < 6L * 60L * 60L * 1000L) {
            return lastCode
        }

        val endpoints = listOf(
            "https://www.cloudflare.com/cdn-cgi/trace",
            "https://1.1.1.1/cdn-cgi/trace"
        )
        for (endpoint in endpoints) {
            try {
                val conn = (java.net.URL(endpoint).openConnection() as java.net.HttpURLConnection).apply {
                    connectTimeout = 2_000
                    readTimeout = 2_000
                    requestMethod = "GET"
                    setRequestProperty("User-Agent", "NeliPlay/3.5")
                }
                if (conn.responseCode in 200..299) {
                    val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                    val locLine = body.lineSequence().firstOrNull { it.startsWith("loc=", ignoreCase = true) }
                    val iso = locLine?.substringAfter("=")?.trim()?.uppercase(Locale.US)
                    if (!iso.isNullOrBlank() && iso.length == 2 && iso.all { it in 'A'..'Z' } && iso != "XX" && iso != "T1") {
                        prefs?.edit()?.putLong(KEY_GEOIP_RESOLVED_AT, System.currentTimeMillis())?.apply()
                        return iso
                    }
                }
                conn.disconnect()
            } catch (_: Throwable) {
            }
        }
        return null
    }

    @SuppressLint("MissingPermission")
    private fun resolveCountryViaCoarseLocation(context: Context): String? {
        return try {
            val locationManager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return null
            val providers = listOf(
                LocationManager.NETWORK_PROVIDER,
                LocationManager.PASSIVE_PROVIDER,
                LocationManager.GPS_PROVIDER
            )
            var bestLocation: Location? = null
            for (provider in providers) {
                val loc = try {
                    if (locationManager.isProviderEnabled(provider)) {
                        locationManager.getLastKnownLocation(provider)
                    } else null
                } catch (_: SecurityException) {
                    null
                } catch (_: Exception) {
                    null
                }
                if (loc != null && (bestLocation == null || loc.time > bestLocation.time)) {
                    bestLocation = loc
                }
            }
            val location = bestLocation ?: return null
            if (!Geocoder.isPresent()) return null
            val geocoder = Geocoder(context, Locale.US)
            @Suppress("DEPRECATION")
            val addresses = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                runCatching { geocoder.getFromLocation(location.latitude, location.longitude, 1) }.getOrNull()
            } else {
                runCatching { geocoder.getFromLocation(location.latitude, location.longitude, 1) }.getOrNull()
            }
            val iso = addresses?.firstOrNull()?.countryCode?.trim()?.uppercase(Locale.US)
            iso?.takeIf { it.length == 2 && it.all { c -> c in 'A'..'Z' } }
        } catch (_: Exception) {
            null
        }
    }

    private fun resolveCountryViaTelephonyNetwork(context: Context): String? {
        return try {
            val tm = context.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager ?: return null
            val netIso = tm.networkCountryIso?.trim()?.uppercase(Locale.US)
            netIso?.takeIf { it.length == 2 && it.all { c -> c in 'A'..'Z' } }
        } catch (_: Exception) {
            null
        }
    }

    private fun resolveCountryViaTelephonySim(context: Context): String? {
        return try {
            val tm = context.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager ?: return null
            val simIso = tm.simCountryIso?.trim()?.uppercase(Locale.US)
            simIso?.takeIf { it.length == 2 && it.all { c -> c in 'A'..'Z' } }
        } catch (_: Exception) {
            null
        }
    }

    private fun resolveCountryViaTelephony(context: Context): String? {
        return resolveCountryViaTelephonyNetwork(context) ?: resolveCountryViaTelephonySim(context)
    }

    private fun resolveTimeZoneCountryCode(): String? {
        val tzId = runCatching { java.util.TimeZone.getDefault().id.orEmpty() }.getOrDefault("")
        return when {
            tzId.equals("Africa/Dar_es_Salaam", ignoreCase = true) -> "TZ"
            tzId.equals("Africa/Nairobi", ignoreCase = true) -> "KE"
            tzId.equals("Africa/Kampala", ignoreCase = true) -> "UG"
            tzId.equals("Africa/Kigali", ignoreCase = true) -> "RW"
            tzId.equals("Africa/Lagos", ignoreCase = true) -> "NG"
            tzId.equals("Africa/Johannesburg", ignoreCase = true) -> "ZA"
            else -> null
        }
    }

    private fun resolveInstantFallbackCountryCode(): String {
        val tzCountry = resolveTimeZoneCountryCode()
        if (tzCountry != null) return tzCountry
        return resolveLocaleCountryCode()
    }

    private fun resolveLocaleCountryCode(): String {
        val code = Locale.getDefault().country.trim().uppercase(Locale.US)
        return if (code.length == 2 && code.all { it in 'A'..'Z' }) code else "US"
    }

    private fun persistRegion(context: Context, info: UserRegionInfo) {
        runCatching {
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
                .putString(KEY_COUNTRY_CODE, info.countryCode)
                .putString(KEY_COUNTRY_NAME, info.countryName)
                .putString(KEY_SOURCE, info.source)
                .apply()
        }
    }

    fun isSwahiliRegionCode(countryCode: String): Boolean {
        return countryCode.trim().uppercase(Locale.US) in swahiliAllowedCountryCodes
    }

    fun resolveCountryDisplayName(countryCode: String): String {
        val upper = countryCode.trim().uppercase(Locale.US)
        return countryNames[upper] ?: runCatching {
            Locale("", upper).getDisplayCountry(Locale.ENGLISH).ifBlank { upper }
        }.getOrDefault(upper)
    }

    fun buildRegionInfo(countryCode: String, source: String, hasPermission: Boolean): UserRegionInfo {
        val normalized = countryCode.trim().uppercase(Locale.US).ifBlank { "US" }
        return UserRegionInfo(
            countryCode = normalized,
            countryName = resolveCountryDisplayName(normalized),
            isSwahiliRegion = isSwahiliRegionCode(normalized),
            isTanzania = normalized == "TZ",
            source = source,
            hasLocationPermission = hasPermission
        )
    }

    /**
     * Checks whether [media] originates from [countryCode] using TMDB productionCountries
     * and provider region metadata (`production`).
     */
    private val englishMarketCodes = setOf("US", "GB", "CA", "AU", "NZ")

    private fun entryMatchesAlias(entryLower: String, alias: String): Boolean {
        if (alias.length > 2) return entryLower.contains(alias)
        if (entryLower == alias) return true
        // Fast zero-allocation whole-token boundary check for 2-letter ISO codes (e.g. "us", "uk")
        var idx = entryLower.indexOf(alias)
        while (idx >= 0) {
            val leftOk = idx == 0 || isCountryTokenSep(entryLower[idx - 1])
            val endIdx = idx + alias.length
            val rightOk = endIdx == entryLower.length || isCountryTokenSep(entryLower[endIdx])
            if (leftOk && rightOk) return true
            idx = entryLower.indexOf(alias, idx + 1)
        }
        return false
    }

    private fun isCountryTokenSep(ch: Char): Boolean {
        return ch == ',' || ch == '/' || ch == ' ' || ch == '-' || ch == '·' || ch == ';' || ch == '|'
    }

    private fun matchesCountryRaw(media: MediaContent, normalizedCode: String): Boolean {
        val aliases = countryAliases[normalizedCode] ?: return false
        for (raw in media.productionCountries) {
            if (raw.isBlank()) continue
            val lower = raw.trim().lowercase(Locale.US)
            for (alias in aliases) {
                if (entryMatchesAlias(lower, alias)) return true
            }
        }
        val prod = media.production
        if (prod.isNotBlank()) {
            val lower = prod.trim().lowercase(Locale.US)
            for (alias in aliases) {
                if (entryMatchesAlias(lower, alias)) return true
            }
        }
        return false
    }

    fun matchesCountry(media: MediaContent, countryCode: String): Boolean {
        val code = countryCode.trim().uppercase(Locale.US)
        if (code.length != 2) return false
        if (countryAliases.containsKey(code)) {
            return matchesCountryRaw(media, code)
        }
        val fallbackAlias = code.lowercase(Locale.US)
        val fallbackName = resolveCountryDisplayName(code).lowercase(Locale.US)
        for (raw in media.productionCountries) {
            if (raw.isBlank()) continue
            val lower = raw.trim().lowercase(Locale.US)
            if (entryMatchesAlias(lower, fallbackAlias) || entryMatchesAlias(lower, fallbackName)) return true
        }
        if (media.production.isNotBlank()) {
            val lower = media.production.trim().lowercase(Locale.US)
            if (entryMatchesAlias(lower, fallbackAlias) || entryMatchesAlias(lower, fallbackName)) return true
        }
        return false
    }

    /**
     * Computes a country affinity score for ranking Hero Slider & Home recommendations:
     * - Direct TMDB/provider country match gets highest priority (+120).
     * - For English-speaking markets (US/GB/CA/AU/NZ), English-language Hollywood/Western releases get a secondary affinity (+35).
     */
    fun countryAffinityScore(media: MediaContent, countryCode: String): Int {
        val code = countryCode.trim().uppercase(Locale.US)
        if (code.isBlank()) return 0
        if (matchesCountry(media, code)) return 120

        if (code in englishMarketCodes) {
            if (media.originalLanguage.equals("en", ignoreCase = true)) {
                return 35
            }
            for (market in englishMarketCodes) {
                if (market != code && matchesCountryRaw(media, market)) {
                    return 35
                }
            }
        }
        return 0
    }

    /**
     * Sorts [items] so titles matching the user's [countryCode] appear first while preserving
     * randomized ordering within matched and non-matched buckets.
     */
    fun prioritizeByCountry(
        items: List<MediaContent>,
        countryCode: String
    ): List<MediaContent> {
        if (items.size <= 1 || countryCode.isBlank()) return items
        val directMatches = ArrayList<MediaContent>()
        val secondaryMatches = ArrayList<MediaContent>()
        val others = ArrayList<MediaContent>()
        for (item in items) {
            val score = countryAffinityScore(item, countryCode)
            when {
                score >= 100 -> directMatches.add(item)
                score >= 30 -> secondaryMatches.add(item)
                else -> others.add(item)
            }
        }
        return buildList(items.size) {
            addAll(directMatches)
            addAll(secondaryMatches)
            addAll(others)
        }
    }
}
