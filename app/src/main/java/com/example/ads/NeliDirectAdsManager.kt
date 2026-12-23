package com.example.ads

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import com.example.data.UserLocationManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.util.Locale
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

data class NeliDirectAdItem(
    val id: String,
    val placement: String, // "slider", "banner", "player_overlay", "popup"
    val enabled: Boolean = true,
    val targetCountries: Set<String> = setOf("TZ"),
    val advertiserName: String = "",
    val headline: String = "",
    val subtitle: String = "",
    val ctaLabel: String = "WhatsApp",
    val imageUrl: String = "",
    val whatsappPhone: String = "",
    val whatsappMessage: String = "",
    val fallbackUrl: String = "",
    val durationSeconds: Int = 5,
    val cropOuterFrame: Boolean = false,
    val priority: Int = 100
) {
    /**
     * Converts bundled `asset://ads/...` URIs into Coil-native `file:///android_asset/ads/...`
     * while leaving live remote Git/CDN `https://...` image URLs untouched.
     */
    fun resolvedImageModel(): String {
        val raw = imageUrl.trim()
        return if (raw.startsWith("asset://", ignoreCase = true)) {
            "file:///android_asset/" + raw.removePrefix("asset://").removePrefix("/")
        } else {
            raw
        }
    }

    fun matchesCountry(countryCode: String): Boolean {
        val clean = countryCode.trim().uppercase(Locale.US)
        if (clean.isBlank()) return false
        return targetCountries.any { it.equals(clean, ignoreCase = true) || it == "*" }
    }
}

/**
 * Manages Tanzania-targeted direct sponsor ads loaded from Git-managed `ads.json`:
 * - Instant 0ms load from bundled `assets/ads.json` (plus cached remote Git `ads.json` on disk).
 * - Optional automatic remote refresh when `remoteAdsJsonUrl` is configured in `ads.json`, so the
 *   owner can update sponsor images, WhatsApp links, and active campaigns directly on Git without
 *   releasing a new APK.
 * - Strictly non-overlapping with Unity Ads, Android TV, Midnight (18+), VIP, Admin, and Free-Forever.
 */
object NeliDirectAdsManager {

    const val PLACEMENT_SLIDER = "slider"
    const val PLACEMENT_BANNER = "banner"
    const val PLACEMENT_PLAYER_OVERLAY = "player_overlay"
    const val PLACEMENT_POPUP = "popup"

    private const val BUNDLED_ADS_ASSET = "ads.json"
    private const val CACHED_REMOTE_ADS_FILE = "neli_direct_ads_remote_cache_v1.json"
    private const val PREFS_NAME = "neli_direct_ads_prefs"
    private const val KEY_LAST_POPUP_SHOWN_MS = "last_popup_shown_ms"
    private const val KEY_LAST_REMOTE_SYNC_MS = "last_remote_sync_ms"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val initialized = AtomicBoolean(false)

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(6, TimeUnit.SECONDS)
            .readTimeout(8, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()
    }

    private val _ads = MutableStateFlow<List<NeliDirectAdItem>>(emptyList())
    val ads: StateFlow<List<NeliDirectAdItem>> = _ads.asStateFlow()

    private val _isDirectPopupVisible = MutableStateFlow(false)
    val isDirectPopupVisible: StateFlow<Boolean> = _isDirectPopupVisible.asStateFlow()

    @Volatile
    private var remoteAdsJsonUrl: String = ""

    @Volatile
    private var refreshIntervalMinutes: Int = 30

    @Volatile
    private var popupCooldownMinutes: Int = 30

    @Volatile
    private var defaultPlayerOverlaySeconds: Int = 5

    @Volatile
    private var hasShownPopupThisSession: Boolean = false

    // Temporarily disabled to keep the app ultra-lightweight and fast (0 extra network calls, 0 sponsor popups/overlays)
    const val DIRECT_ADS_ENABLED: Boolean = false

    fun initialize(context: Context) {
        if (!DIRECT_ADS_ENABLED) {
            _ads.value = emptyList()
            _isDirectPopupVisible.value = false
            return
        }
        val appCtx = context.applicationContext
        if (com.example.ui.tv.NeliTvDetector.isTelevision(appCtx)) {
            _ads.value = emptyList()
            _isDirectPopupVisible.value = false
            return
        }
        if (initialized.compareAndSet(false, true)) {
            loadBestLocalAdsJson(appCtx)
        }
        maybeRefreshRemoteAdsAsync(appCtx)
    }

    private fun loadBestLocalAdsJson(context: Context) {
        val bundledRaw = readBundledAsset(context)
        val cachedFile = File(context.filesDir, CACHED_REMOTE_ADS_FILE)
        val cachedRaw = runCatching {
            if (cachedFile.exists() && cachedFile.length() > 32L) {
                cachedFile.readText(Charsets.UTF_8)
            } else {
                ""
            }
        }.getOrDefault("")

        // Parse bundled first so remote URL / defaults are known, then overlay cached remote if valid
        if (bundledRaw.isNotBlank()) {
            applyParsedAdsJson(bundledRaw)
        }
        if (cachedRaw.isNotBlank()) {
            val cachedParsed = parseAdsJson(cachedRaw)
            if (cachedParsed != null && cachedParsed.items.isNotEmpty()) {
                _ads.value = cachedParsed.items
                if (cachedParsed.remoteUrl.isNotBlank()) remoteAdsJsonUrl = cachedParsed.remoteUrl
                popupCooldownMinutes = cachedParsed.popupCooldownMinutes
                defaultPlayerOverlaySeconds = cachedParsed.playerOverlayDurationSeconds
                refreshIntervalMinutes = cachedParsed.refreshIntervalMinutes
            }
        }
    }

    private fun readBundledAsset(context: Context): String {
        return runCatching {
            context.assets.open(BUNDLED_ADS_ASSET).bufferedReader(Charsets.UTF_8).use { it.readText() }
        }.getOrDefault("")
    }

    private fun maybeRefreshRemoteAdsAsync(context: Context) {
        val url = remoteAdsJsonUrl.trim()
        if (!url.startsWith("https://", ignoreCase = true) && !url.startsWith("http://", ignoreCase = true)) {
            return
        }
        if (!NeliAdManager.isDeviceOnline(context)) return

        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val lastSyncMs = prefs.getLong(KEY_LAST_REMOTE_SYNC_MS, 0L)
        val intervalMs = refreshIntervalMinutes.coerceAtLeast(5) * 60_000L
        if (System.currentTimeMillis() - lastSyncMs < intervalMs) return

        scope.launch {
            runCatching {
                val req = Request.Builder()
                    .url(url)
                    .header("Accept", "application/json")
                    .header("Cache-Control", "no-cache")
                    .build()
                httpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@use
                    val body = resp.body?.string().orEmpty().trim()
                    val parsed = parseAdsJson(body) ?: return@use
                    if (parsed.items.isNotEmpty()) {
                        _ads.value = parsed.items
                        popupCooldownMinutes = parsed.popupCooldownMinutes
                        defaultPlayerOverlaySeconds = parsed.playerOverlayDurationSeconds
                        refreshIntervalMinutes = parsed.refreshIntervalMinutes
                        val tmp = File(context.filesDir, "$CACHED_REMOTE_ADS_FILE.tmp")
                        val target = File(context.filesDir, CACHED_REMOTE_ADS_FILE)
                        tmp.writeText(body, Charsets.UTF_8)
                        tmp.renameTo(target)
                        prefs.edit().putLong(KEY_LAST_REMOTE_SYNC_MS, System.currentTimeMillis()).apply()
                    }
                }
            }
        }
    }

    private data class ParsedAdsPayload(
        val remoteUrl: String,
        val refreshIntervalMinutes: Int,
        val popupCooldownMinutes: Int,
        val playerOverlayDurationSeconds: Int,
        val items: List<NeliDirectAdItem>
    )

    private fun applyParsedAdsJson(raw: String) {
        val parsed = parseAdsJson(raw) ?: return
        if (parsed.remoteUrl.isNotBlank()) remoteAdsJsonUrl = parsed.remoteUrl
        refreshIntervalMinutes = parsed.refreshIntervalMinutes
        popupCooldownMinutes = parsed.popupCooldownMinutes
        defaultPlayerOverlaySeconds = parsed.playerOverlayDurationSeconds
        _ads.value = parsed.items
    }

    private fun parseAdsJson(raw: String): ParsedAdsPayload? {
        if (raw.isBlank()) return null
        return runCatching {
            val root = JSONObject(raw)
            val remoteUrl = root.optString("remoteAdsJsonUrl", "").trim()
            val refreshMins = root.optInt("refreshIntervalMinutes", 30).coerceIn(5, 720)
            val popupMins = root.optInt("popupCooldownMinutes", 30).coerceIn(1, 1440)
            val playerSecs = root.optInt("playerOverlayDurationSeconds", 5).coerceIn(3, 15)

            val arr = root.optJSONArray("ads") ?: return@runCatching ParsedAdsPayload(
                remoteUrl = remoteUrl,
                refreshIntervalMinutes = refreshMins,
                popupCooldownMinutes = popupMins,
                playerOverlayDurationSeconds = playerSecs,
                items = emptyList()
            )

            val list = ArrayList<NeliDirectAdItem>(arr.length())
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val id = o.optString("id", "").trim()
                val placement = o.optString("placement", "").trim().lowercase(Locale.US)
                val imageUrl = o.optString("imageUrl", "").trim()
                if (id.isBlank() || placement.isBlank() || imageUrl.isBlank()) continue

                val countries = linkedSetOf<String>()
                val cArr = o.optJSONArray("targetCountries")
                if (cArr != null && cArr.length() > 0) {
                    for (c in 0 until cArr.length()) {
                        val code = cArr.optString(c, "").trim().uppercase(Locale.US)
                        if (code.isNotBlank()) countries.add(code)
                    }
                } else {
                    countries.add("TZ")
                }

                list.add(
                    NeliDirectAdItem(
                        id = id,
                        placement = placement,
                        enabled = o.optBoolean("enabled", true),
                        targetCountries = countries,
                        advertiserName = o.optString("advertiserName", "Sponsored").trim(),
                        headline = o.optString("headline", "").trim(),
                        subtitle = o.optString("subtitle", "").trim(),
                        ctaLabel = o.optString("ctaLabel", "WhatsApp").trim().ifBlank { "WhatsApp" },
                        imageUrl = imageUrl,
                        whatsappPhone = o.optString("whatsappPhone", "").trim(),
                        whatsappMessage = o.optString("whatsappMessage", "").trim(),
                        fallbackUrl = o.optString("fallbackUrl", "").trim(),
                        durationSeconds = o.optInt("durationSeconds", playerSecs).coerceIn(3, 15),
                        cropOuterFrame = o.optBoolean("cropOuterFrame", false),
                        priority = o.optInt("priority", 100)
                    )
                )
            }
            ParsedAdsPayload(
                remoteUrl = remoteUrl,
                refreshIntervalMinutes = refreshMins,
                popupCooldownMinutes = popupMins,
                playerOverlayDurationSeconds = playerSecs,
                items = list.sortedByDescending { it.priority }
            )
        }.getOrNull()
    }

    /**
     * Production mode strictly locked to Tanzania (`TZ`) ONLY.
     */
    const val SIMULATOR_PREVIEW_ALL_COUNTRIES: Boolean = false

    private val shownPlayerOverlayMediaKeys = java.util.concurrent.ConcurrentHashMap<String, Long>()
    private const val PLAYER_OVERLAY_MEDIA_DEDUP_MS: Long = 10 * 60_000L

    /**
     * Returns true if the current user is exempt from ALL ads (Premium/VIP subscription,
     * Free-Forever VIP email, or Admin account).
     */
    fun isAccountAdFree(context: Context): Boolean {
        val subState = com.example.data.NeliSubscriptionManager.subscriptionState.value
        val activeEmail = subState.linkedUserEmail.ifBlank { NeliAdManager.currentSignedInEmail.value }
        if (subState.isActiveNow) return true
        if (NeliAdManager.isEmailExemptFromAdsAndLimits(activeEmail)) return true
        if (NeliAdManager.isEmailExemptFromAdsAndLimits(NeliAdManager.currentSignedInEmail.value)) return true
        if (com.example.data.NeliAdminManager.isAdminSessionActive.value) return true
        return false
    }

    fun hasRecentlyShownPlayerOverlay(mediaKey: String, nowMs: Long = System.currentTimeMillis()): Boolean {
        val clean = mediaKey.trim()
        if (clean.isBlank()) return false
        val last = shownPlayerOverlayMediaKeys[clean] ?: return false
        return (nowMs - last) < PLAYER_OVERLAY_MEDIA_DEDUP_MS
    }

    fun markPlayerOverlayShown(mediaKey: String, nowMs: Long = System.currentTimeMillis()) {
        val clean = mediaKey.trim()
        if (clean.isNotBlank()) {
            shownPlayerOverlayMediaKeys[clean] = nowMs
        }
    }

    /**
     * Strict production guard for direct sponsor ads:
     * - ZERO ads for Premium/VIP, Free-Forever VIP emails, Admin accounts, or Midnight (18+).
     * - ZERO overlap with active Unity fullscreen ads.
     * - Strictly Tanzania (`TZ`) ONLY.
     * - On Android TV: ONLY `slider` and `player_overlay` are permitted (NO popup, NO inline banner, NO Unity Ads).
     */
    fun canShowDirectAdsNow(
        context: Context,
        countryCode: String = UserLocationManager.regionInfo.value.countryCode,
        isMidnightContext: Boolean = false,
        placement: String? = null
    ): Boolean {
        if (!DIRECT_ADS_ENABLED) return false
        // Strict TV-only rule: ZERO advertisements anywhere on Android TV
        if (com.example.ui.tv.NeliTvDetector.isTelevision(context)) return false
        if (isAccountAdFree(context)) return false
        if (isMidnightContext || NeliAdManager.diagnosticsState.value.isMidnightSuppressed) return false
        if (NeliAdManager.isAdCurrentlyDisplaying.value) return false

        if (SIMULATOR_PREVIEW_ALL_COUNTRIES) return true
        return countryCode.trim().equals("TZ", ignoreCase = true)
    }

    fun getActiveAdsForPlacement(
        context: Context,
        placement: String,
        countryCode: String = UserLocationManager.regionInfo.value.countryCode,
        isMidnightContext: Boolean = false
    ): List<NeliDirectAdItem> {
        if (!DIRECT_ADS_ENABLED) return emptyList()
        if (!canShowDirectAdsNow(context, countryCode, isMidnightContext, placement)) return emptyList()
        return _ads.value.filter { item ->
            item.enabled &&
                item.placement.equals(placement, ignoreCase = true) &&
                (SIMULATOR_PREVIEW_ALL_COUNTRIES || item.matchesCountry(countryCode))
        }
    }

    fun shouldShowLaunchPopup(
        context: Context,
        countryCode: String = UserLocationManager.regionInfo.value.countryCode
    ): NeliDirectAdItem? {
        if (!DIRECT_ADS_ENABLED) return null
        if (com.example.ui.tv.NeliTvDetector.isTelevision(context)) return null
        if (hasShownPopupThisSession) return null
        if (!canShowDirectAdsNow(context, countryCode, isMidnightContext = false, placement = PLACEMENT_POPUP)) return null
        val popupAd = getActiveAdsForPlacement(context, PLACEMENT_POPUP, countryCode).firstOrNull()
            ?: return null
        if (!SIMULATOR_PREVIEW_ALL_COUNTRIES) {
            val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val lastShown = prefs.getLong(KEY_LAST_POPUP_SHOWN_MS, 0L)
            val cooldownMs = popupCooldownMinutes.coerceAtLeast(1) * 60_000L
            if (lastShown > 0L && (System.currentTimeMillis() - lastShown) < cooldownMs) {
                return null
            }
        }
        return popupAd
    }

    fun markPopupVisible(context: Context, visible: Boolean) {
        _isDirectPopupVisible.value = visible
        if (visible) {
            hasShownPopupThisSession = true
            runCatching {
                context.applicationContext
                    .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    .edit()
                    .putLong(KEY_LAST_POPUP_SHOWN_MS, System.currentTimeMillis())
                    .apply()
            }
        }
    }

    /**
     * Opens WhatsApp directly to the sponsor's Tanzania number with the pre-filled Swahili message,
     * trying standard WhatsApp, WhatsApp Business, and finally the official `https://wa.me` link.
     */
    fun openDirectAdAction(context: Context, ad: NeliDirectAdItem) {
        if (com.example.ui.tv.NeliTvDetector.isTelevision(context)) return
        val digits = ad.whatsappPhone.filter { it.isDigit() }
        if (digits.length >= 9) {
            val encodedMsg = Uri.encode(ad.whatsappMessage.ifBlank {
                "Habari ${ad.advertiserName}! Nimeona tangazo lenu kwenye NeliPlay App, ningependa kupata maelezo zaidi."
            })
            val waUri = Uri.parse("https://wa.me/$digits?text=$encodedMsg")

            // 1. Try WhatsApp consumer app directly
            if (tryStartActivity(context, Intent(Intent.ACTION_VIEW, waUri).setPackage("com.whatsapp"))) {
                return
            }
            // 2. Try WhatsApp Business directly
            if (tryStartActivity(context, Intent(Intent.ACTION_VIEW, waUri).setPackage("com.whatsapp.w4b"))) {
                return
            }
            // 3. Fallback to generic wa.me handler (browser or WhatsApp resolver)
            if (tryStartActivity(context, Intent(Intent.ACTION_VIEW, waUri))) {
                return
            }
        }

        val fallback = ad.fallbackUrl.trim()
        if (fallback.startsWith("http://", ignoreCase = true) || fallback.startsWith("https://", ignoreCase = true)) {
            tryStartActivity(context, Intent(Intent.ACTION_VIEW, Uri.parse(fallback)))
        }
    }

    private fun tryStartActivity(context: Context, intent: Intent): Boolean {
        return try {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            true
        } catch (_: ActivityNotFoundException) {
            false
        } catch (_: Throwable) {
            false
        }
    }
}
