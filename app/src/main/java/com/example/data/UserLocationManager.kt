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
    val source: String = "locale",
    val hasLocationPermission: Boolean = false
)

/**
 * Location-aware regional personalization manager for NeliPlay:
 * - Uses least-privilege ACCESS_COARSE_LOCATION + Geocoder when granted to determine user country.
 * - Falls back gracefully to Telephony network/SIM country ISO and device Locale when location is denied/unavailable.
 * - Enforces regional content rules:
 *   * Swahili narrated content is shown ONLY for Tanzania (TZ) and Kenya (KE).
 *   * Users in other countries (e.g., US, GB, CA, IN, KR, JP, etc.) see movies matching their country first
 *     using TMDB productionCountries + provider region metadata, with Swahili narrated content hidden.
 */
object UserLocationManager {

    private const val PREFS_NAME = "neli_user_region_prefs"
    private const val KEY_COUNTRY_CODE = "country_code"
    private const val KEY_COUNTRY_NAME = "country_name"
    private const val KEY_SOURCE = "country_source"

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

    private val _regionInfo = MutableStateFlow(buildRegionInfo(resolveLocaleCountryCode(), "locale", hasPermission = false))
    val regionInfo: StateFlow<UserRegionInfo> = _regionInfo.asStateFlow()

    @Volatile
    private var initialized = false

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
                    _regionInfo.value = buildRegionInfo(cachedCode, cachedSource, hasPerm)
                }
            }
        }
        refreshLocation(appContext)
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
            val (resolvedCode, resolvedSource) = resolveCountryCodeInternal(appContext, hasPerm)
            val info = buildRegionInfo(resolvedCode, resolvedSource, hasPerm)
            _regionInfo.value = info
            persistRegion(appContext, info)
        }
    }

    private fun resolveCountryCodeInternal(context: Context, hasLocationPermission: Boolean): Pair<String, String> {
        if (hasLocationPermission) {
            val geoCountry = resolveCountryViaCoarseLocation(context)
            if (geoCountry != null && geoCountry.length == 2) {
                return geoCountry to "location"
            }
        }
        val telephonyCountry = resolveCountryViaTelephony(context)
        if (telephonyCountry != null && telephonyCountry.length == 2) {
            return telephonyCountry to "network"
        }
        return resolveLocaleCountryCode() to "locale"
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
                // Synchronous fallback still supported on IO dispatcher when listener is unnecessary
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

    private fun resolveCountryViaTelephony(context: Context): String? {
        return try {
            val tm = context.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager ?: return null
            val netIso = tm.networkCountryIso?.trim()?.uppercase(Locale.US)
            if (!netIso.isNullOrBlank() && netIso.length == 2 && netIso.all { it in 'A'..'Z' }) {
                return netIso
            }
            val simIso = tm.simCountryIso?.trim()?.uppercase(Locale.US)
            if (!simIso.isNullOrBlank() && simIso.length == 2 && simIso.all { it in 'A'..'Z' }) {
                return simIso
            }
            null
        } catch (_: Exception) {
            null
        }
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
            source = source,
            hasLocationPermission = hasPermission
        )
    }

    /**
     * Checks whether [media] originates from [countryCode] using TMDB productionCountries
     * and provider region metadata (`production`).
     */
    fun matchesCountry(media: MediaContent, countryCode: String): Boolean {
        val code = countryCode.trim().uppercase(Locale.US)
        if (code.length != 2) return false
        val aliases = countryAliases[code] ?: setOf(
            code.lowercase(Locale.US),
            resolveCountryDisplayName(code).lowercase(Locale.US)
        )
        val combinedCountries = buildList {
            addAll(media.productionCountries)
            if (media.production.isNotBlank()) add(media.production)
        }.map { it.trim().lowercase(Locale.US) }.filter { it.isNotBlank() }

        if (combinedCountries.isEmpty()) return false

        return combinedCountries.any { entry ->
            aliases.any { alias ->
                if (alias.length <= 2) {
                    entry == alias ||
                        entry.split(",", "/", " ", "-", "·").any { token -> token.trim() == alias }
                } else {
                    entry.contains(alias)
                }
            }
        }
    }

    /**
     * Computes a country affinity score for ranking Hero Slider & Home recommendations:
     * - Direct TMDB/provider country match gets highest priority (+120).
     * - For English-speaking markets (US/GB/CA/AU/NZ), English-language Hollywood/Western releases get a secondary affinity (+30).
     */
    fun countryAffinityScore(media: MediaContent, countryCode: String): Int {
        val code = countryCode.trim().uppercase(Locale.US)
        if (code.isBlank()) return 0
        if (matchesCountry(media, code)) return 120

        val englishMarkets = setOf("US", "GB", "CA", "AU", "NZ")
        if (code in englishMarkets) {
            val anyWestern = englishMarkets.any { matchesCountry(media, it) }
            if (anyWestern || media.originalLanguage.equals("en", ignoreCase = true)) {
                return 35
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
