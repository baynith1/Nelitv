package com.example.celebration

import android.content.Context
import android.os.SystemClock
import com.example.data.MediaContentRepository
import com.example.data.NeliAdminManager
import com.example.data.UserLocationManager
import com.example.data.local.UserAccountEntity
import com.example.model.MediaContent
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
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import java.util.UUID

/**
 * NELIPLAY GLOBAL CELEBRATION ENGINE (Android Mobile & Android TV)
 *
 * Responsibilities:
 * - Separate Confirmed Country vs Local IANA Timezone (never requires GPS)
 * - Automatic Holiday Detection, Priority Collision Resolution, & Instant Theme/Logo Restoration
 * - Smart New/Returning/Guest User Personalization (never uses email; falls back to "Dear NeliPlay User")
 * - Occasion-Based Movie & Series Recommendations from real NeliPlay catalog
 * - Server-Time-Enforced Temporary Free Celebration Access with Automatic Expiration
 * - Super Thanks Milestones & Pending Catch-Up Notification Queue
 * - Offline-First Calendar & Preferences Cache + Authorized Admin Studio & Testing Simulator
 */
object NeliCelebrationEngine {

    private const val PREFS_NAME = "neli_global_celebration_engine_v1"
    private const val KEY_CONFIRMED_COUNTRY = "confirmed_country_iso"
    private const val KEY_REGION_CODE = "region_code"
    private const val KEY_IS_MANUAL_COUNTRY = "is_manual_country"
    private const val KEY_DETECTION_SOURCE = "detection_source"
    private const val KEY_LAST_DETECTION_MS = "last_detection_ms"
    private const val KEY_GUEST_ID = "persistent_guest_id"
    private const val KEY_FIRST_SEEN_MS = "first_seen_ms"
    private const val KEY_SESSION_COUNT = "session_count"
    private const val KEY_SHOWN_WELCOMES = "shown_welcome_keys"
    private const val KEY_SHOWN_SUPER_THANKS = "shown_super_thanks_keys"
    private const val KEY_DELIVERED_NOTIFS = "delivered_celebration_notif_keys"
    private const val KEY_PENDING_CATCHUP_JSON = "pending_catchup_json"
    private const val KEY_CUSTOM_EVENTS_JSON = "admin_custom_events_json"
    private const val KEY_DISABLED_EVENT_IDS = "admin_disabled_event_ids"
    private const val KEY_EVENT_OVERRIDES_JSON = "admin_event_overrides_json"
    private const val KEY_PROMOTIONS_JSON = "celebration_promotions_json"
    private const val KEY_PREFS_THEMES = "pref_holiday_themes"
    private const val KEY_PREFS_ANIMATIONS = "pref_festive_animations"
    private const val KEY_PREFS_POPUPS = "pref_greeting_popups"
    private const val KEY_PREFS_LOCK_NOTIFS = "pref_lock_screen_notifs"
    private const val KEY_PREFS_RECS = "pref_movie_recs"
    private const val KEY_PREFS_FREE_ACCESS = "pref_free_access_ann"
    private const val KEY_PREFS_SUPER_THANKS = "pref_super_thanks"
    private const val KEY_PREFS_TV_TIMER = "pref_tv_auto_dismiss_sec"
    private const val KEY_SERVER_TIME_BASE_MS = "trusted_server_time_base_ms"
    private const val KEY_SERVER_TIME_ELAPSED_MS = "trusted_server_time_elapsed_ms"

    private const val FIREBASE_RTDB_BASE = "https://nelitv-default-rtdb.firebaseio.com"
    const val FALLBACK_USER_NAME = "Dear NeliPlay User"

    private val engineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var liveTickerJob: Job? = null

    @Volatile
    private var appContextRef: Context? = null

    @Volatile
    private var initialized: Boolean = false

    @Volatile
    private var currentUserSnapshot: UserAccountEntity? = null

    // Monotonic server time tracking (prevents manual device clock rollback bypass!)
    @Volatile
    private var trustedServerSyncWallMs: Long = 0L

    @Volatile
    private var trustedServerSyncElapsedMs: Long = 0L

    private val _state = MutableStateFlow(CelebrationRuntimeState())
    val state: StateFlow<CelebrationRuntimeState> = _state.asStateFlow()

    private val _allEvents = MutableStateFlow<List<CelebrationEvent>>(NeliGlobalHolidayCatalog.builtInEvents)
    val allEvents: StateFlow<List<CelebrationEvent>> = _allEvents.asStateFlow()

    private val _promotions = MutableStateFlow<List<CelebrationFreeAccessPromo>>(emptyList())
    val promotions: StateFlow<List<CelebrationFreeAccessPromo>> = _promotions.asStateFlow()

    private val _auditLog = MutableStateFlow<List<String>>(emptyList())
    val auditLog: StateFlow<List<String>> = _auditLog.asStateFlow()

    fun initialize(context: Context, user: UserAccountEntity? = null) {
        val appCtx = context.applicationContext
        appContextRef = appCtx
        if (user != null) {
            currentUserSnapshot = user
        }
        val prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

        if (!initialized) {
            initialized = true
            // Persistent anonymous guest ID & session tracking
            if (prefs.getString(KEY_GUEST_ID, "").isNullOrBlank()) {
                prefs.edit().putString(KEY_GUEST_ID, "guest_${UUID.randomUUID().toString().take(12)}").apply()
            }
            val nowMs = System.currentTimeMillis()
            val firstSeen = prefs.getLong(KEY_FIRST_SEEN_MS, 0L)
            val prevSessions = prefs.getInt(KEY_SESSION_COUNT, 0)
            prefs.edit()
                .putLong(KEY_FIRST_SEEN_MS, if (firstSeen > 0L) firstSeen else nowMs)
                .putInt(KEY_SESSION_COUNT, prevSessions + 1)
                .apply()

            loadCachedAdminOverrides(prefs)
            loadCachedPromotions(prefs)
            loadPreferencesFromDisk(prefs)

            // Restore cached server time baseline if within same boot session
            val savedWall = prefs.getLong(KEY_SERVER_TIME_BASE_MS, 0L)
            val savedElapsed = prefs.getLong(KEY_SERVER_TIME_ELAPSED_MS, 0L)
            val curElapsed = SystemClock.elapsedRealtime()
            if (savedWall > 0L && savedElapsed > 0L && curElapsed >= savedElapsed) {
                trustedServerSyncWallMs = savedWall
                trustedServerSyncElapsedMs = savedElapsed
            }

            startLiveClockWatcher(appCtx)
        }

        refreshCountryAndTimezone(appCtx)
        evaluateNow(appCtx)

        // Background sync: trusted server time, remote holiday overrides & authorized promotions
        engineScope.launch {
            syncTrustedServerTime(appCtx)
            syncRemoteCalendarAndPromotions(appCtx)
            evaluateNow(appCtx)
            deliverCatchUpIfRelevant(appCtx)
        }
    }

    fun onUserAccountChanged(context: Context, user: UserAccountEntity?) {
        currentUserSnapshot = user
        appContextRef = context.applicationContext
        evaluateNow(context.applicationContext)
    }

    fun onAppEnteredForeground(context: Context) {
        val appCtx = context.applicationContext
        appContextRef = appCtx
        if (!initialized) {
            initialize(appCtx, currentUserSnapshot)
            return
        }
        engineScope.launch {
            refreshCountryAndTimezone(appCtx)
            evaluateNow(appCtx)
            syncTrustedServerTime(appCtx)
            evaluateNow(appCtx)
            deliverCatchUpIfRelevant(appCtx)
        }
    }

    @Volatile
    private var dateReceiverRegistered: Boolean = false

    private fun computeMillisUntilNextLocalMidnight(): Long {
        val now = Calendar.getInstance()
        val nextMidnight = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 1)
            set(Calendar.MILLISECOND, 0)
            add(Calendar.DAY_OF_YEAR, 1)
        }
        return (nextMidnight.timeInMillis - now.timeInMillis).coerceIn(1_000L, 24L * 60L * 60L * 1000L + 5_000L)
    }

    private fun registerDateChangeReceiver(appCtx: Context) {
        if (dateReceiverRegistered) return
        dateReceiverRegistered = true
        try {
            val filter = android.content.IntentFilter().apply {
                addAction(android.content.Intent.ACTION_DATE_CHANGED)
                addAction(android.content.Intent.ACTION_TIME_CHANGED)
                addAction(android.content.Intent.ACTION_TIMEZONE_CHANGED)
            }
            val receiver = object : android.content.BroadcastReceiver() {
                override fun onReceive(context: Context?, intent: android.content.Intent?) {
                    engineScope.launch {
                        refreshCountryAndTimezone(appCtx)
                        evaluateNow(appCtx)
                    }
                }
            }
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
                appCtx.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                @Suppress("UnspecifiedRegisterReceiverFlag")
                appCtx.registerReceiver(receiver, filter)
            }
        } catch (_: Throwable) {
            dateReceiverRegistered = false
        }
    }

    private fun startLiveClockWatcher(appCtx: Context) {
        registerDateChangeReceiver(appCtx)
        liveTickerJob?.cancel()
        liveTickerJob = engineScope.launch {
            while (isActive) {
                val msToMidnight = computeMillisUntilNextLocalMidnight()
                // Sleep until exact 00:00:01 midnight OR 60s safety check (whichever is sooner)
                delay(minOf(msToMidnight, 60_000L))
                evaluateNow(appCtx)
            }
        }
    }

    /**
     * Returns trusted server time (in epoch ms) using monotonic elapsedRealtime delta,
     * or null if server time has never been verified during this device boot.
     */
    fun getTrustedServerNowMs(): Long? {
        val baseWall = trustedServerSyncWallMs
        val baseElapsed = trustedServerSyncElapsedMs
        val curElapsed = SystemClock.elapsedRealtime()
        if (baseWall <= 0L || baseElapsed <= 0L || curElapsed < baseElapsed) return null
        return baseWall + (curElapsed - baseElapsed)
    }

    /**
     * Syncs trusted server clock via HTTP Date header from Firebase/Cloudflare without needing extra libraries.
     */
    private fun syncTrustedServerTime(context: Context) {
        val endpoints = listOf(
            "$FIREBASE_RTDB_BASE/.json?shallow=true",
            "https://www.google.com/generate_204"
        )
        for (urlStr in endpoints) {
            try {
                val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                    requestMethod = "HEAD"
                    connectTimeout = 4500
                    readTimeout = 4500
                    instanceFollowRedirects = false
                }
                conn.connect()
                val headerDateMs = conn.date
                conn.disconnect()
                if (headerDateMs > 1_700_000_000_000L) {
                    val elapsed = SystemClock.elapsedRealtime()
                    trustedServerSyncWallMs = headerDateMs
                    trustedServerSyncElapsedMs = elapsed
                    context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                        .edit()
                        .putLong(KEY_SERVER_TIME_BASE_MS, headerDateMs)
                        .putLong(KEY_SERVER_TIME_ELAPSED_MS, elapsed)
                        .apply()
                    return
                }
            } catch (_: Exception) {
            }
        }
    }

    /**
     * Separate Country & Timezone resolution (ZERO GPS required!).
     * A Tanzanian user traveling to the UK keeps their confirmed TZ country preference while using local UK timezone.
     */
    private fun refreshCountryAndTimezone(context: Context) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val isManual = prefs.getBoolean(KEY_IS_MANUAL_COUNTRY, false)
        val savedConfirmed = prefs.getString(KEY_CONFIRMED_COUNTRY, "").orEmpty().trim().uppercase(Locale.US)
        val savedRegion = prefs.getString(KEY_REGION_CODE, "").orEmpty().trim().uppercase(Locale.US)
        val localTz = TimeZone.getDefault().id

        val regionInfo = UserLocationManager.regionInfo.value
        val detectedIso = regionInfo.countryCode.trim().uppercase(Locale.US)
            .takeIf { it.length == 2 }
            ?: Locale.getDefault().country.trim().uppercase(Locale.US).takeIf { it.length == 2 }
            ?: "TZ"
        val detectedSource = regionInfo.source.ifBlank { "locale" }

        // Keep confirmed country preference separate from device timezone changes!
        val confirmedIso = when {
            isManual && savedConfirmed.length == 2 -> savedConfirmed
            savedConfirmed.length == 2 -> savedConfirmed
            else -> detectedIso
        }

        if (savedConfirmed.length != 2) {
            prefs.edit()
                .putString(KEY_CONFIRMED_COUNTRY, confirmedIso)
                .putString(KEY_DETECTION_SOURCE, detectedSource)
                .putLong(KEY_LAST_DETECTION_MS, System.currentTimeMillis())
                .apply()
        }

        val countryName = NeliGlobalHolidayCatalog.SUPPORTED_COUNTRIES
            .firstOrNull { it.first.equals(confirmedIso, ignoreCase = true) }?.second
            ?: Locale("", confirmedIso).displayCountry.ifBlank { confirmedIso }

        val profile = CountryTimezoneProfile(
            detectedCountryIso = detectedIso,
            confirmedCountryIso = confirmedIso,
            countryName = countryName,
            regionCode = savedRegion,
            ianaTimezone = localTz,
            detectionSource = if (isManual) "manual" else detectedSource,
            isManualCountryOverride = isManual,
            lastSuccessfulDetectionMs = prefs.getLong(KEY_LAST_DETECTION_MS, System.currentTimeMillis())
        )
        _state.value = _state.value.copy(profile = profile)
    }

    fun setManualCountry(context: Context, countryIso: String, regionCode: String = "") {
        val appCtx = context.applicationContext
        val clean = countryIso.trim().uppercase(Locale.US).takeIf { it.length == 2 } ?: return
        val cleanRegion = regionCode.trim().uppercase(Locale.US)
        appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_CONFIRMED_COUNTRY, clean)
            .putString(KEY_REGION_CODE, cleanRegion)
            .putBoolean(KEY_IS_MANUAL_COUNTRY, true)
            .putString(KEY_DETECTION_SOURCE, "manual")
            .putLong(KEY_LAST_DETECTION_MS, System.currentTimeMillis())
            .apply()
        refreshCountryAndTimezone(appCtx)
        evaluateNow(appCtx)
    }

    fun resetCountryToAutoDetected(context: Context) {
        val appCtx = context.applicationContext
        val detected = UserLocationManager.regionInfo.value.countryCode.trim().uppercase(Locale.US)
            .takeIf { it.length == 2 } ?: "TZ"
        appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_CONFIRMED_COUNTRY, detected)
            .putString(KEY_REGION_CODE, "")
            .putBoolean(KEY_IS_MANUAL_COUNTRY, false)
            .putString(KEY_DETECTION_SOURCE, UserLocationManager.regionInfo.value.source.ifBlank { "auto" })
            .putLong(KEY_LAST_DETECTION_MS, System.currentTimeMillis())
            .apply()
        refreshCountryAndTimezone(appCtx)
        evaluateNow(appCtx)
    }

    /**
     * Resolves a respectful personal display name.
     * NEVER uses the user's email address as their name!
     * Falls back strictly to "Dear NeliPlay User".
     */
    fun resolvePersonalizedName(user: UserAccountEntity?, simulation: CelebrationSimulationConfig = _state.value.simulation): String {
        if (simulation.enabled) {
            val simClean = sanitizePersonalName(simulation.userName)
            return simClean ?: FALLBACK_USER_NAME
        }
        val candidate = user?.realName?.trim().orEmpty()
        return sanitizePersonalName(candidate) ?: FALLBACK_USER_NAME
    }

    fun sanitizePersonalName(raw: String?): String? {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isBlank()) return null
        if (trimmed.contains("@")) return null // Never use email address as personal name!
        if (trimmed.equals("guest", ignoreCase = true) || trimmed.equals("user", ignoreCase = true)) return null
        val firstWordOrShort = if (trimmed.length > 26) trimmed.substringBefore(" ").take(26) else trimmed
        return firstWordOrShort.takeIf { it.isNotBlank() && !it.contains("@") }
    }

    fun formatGreetingTitle(event: CelebrationEvent, userName: String): String {
        return event.greetingTitleTemplate.replace("{name}", userName)
    }

    /**
     * Evaluates active holidays, priority collisions, automatic original theme/logo restoration,
     * server-verified promotional access, welcome popups, and Super Thanks milestones.
     */
    fun evaluateNow(context: Context? = appContextRef) {
        val appCtx = context?.applicationContext ?: appContextRef
        val cur = _state.value
        val sim = cur.simulation
        val prefsObj = cur.preferences

        val effectiveCountry = if (sim.enabled) sim.countryIso.uppercase(Locale.US) else cur.profile.confirmedCountryIso
        val effectiveRegion = if (sim.enabled) sim.regionCode.uppercase(Locale.US) else cur.profile.regionCode
        val effectiveTz = TimeZone.getTimeZone(if (sim.enabled) sim.ianaTimezone else cur.profile.ianaTimezone)

        val evalNowMs: Long = if (sim.enabled) {
            Calendar.getInstance(effectiveTz).apply {
                clear()
                set(sim.year, (sim.month - 1).coerceIn(0, 11), sim.day.coerceIn(1, 31), 12, 0, 0)
            }.timeInMillis
        } else {
            System.currentTimeMillis()
        }

        val evalCal = Calendar.getInstance(effectiveTz).apply { timeInMillis = evalNowMs }
        val evalYear = evalCal.get(Calendar.YEAR)

        val eventsPool = _allEvents.value
        val matchedWindows = mutableListOf<ResolvedCelebrationWindow>()

        for (event in eventsPool) {
            if (!event.isActive) continue
            // Match country & optional region
            val countryMatches = event.countryIso.equals("GLOBAL", ignoreCase = true) ||
                event.countryIso.equals(effectiveCountry, ignoreCase = true)
            if (!countryMatches) continue
            if (event.regionCode.isNotBlank() && effectiveRegion.isNotBlank() &&
                !event.regionCode.equals(effectiveRegion, ignoreCase = true)
            ) {
                continue
            }
            // If forcedHolidayId is specified in simulator, honor it directly
            if (sim.enabled && !sim.forcedHolidayId.isNullOrBlank()) {
                if (event.id == sim.forcedHolidayId) {
                    val forcedWin = ResolvedCelebrationWindow(
                        event = event,
                        officialDateIso = String.format(Locale.US, "%04d-%02d-%02d", sim.year, sim.month, sim.day),
                        startLocalEpochMs = evalNowMs - 3_600_000L,
                        endLocalEpochMs = evalNowMs + 82_800_000L,
                        applicableTimezone = effectiveTz.id
                    )
                    matchedWindows.add(forcedWin)
                }
                continue
            }

            // Check evalYear and adjacent year boundary (e.g. Dec 31 / Jan 1)
            for (y in listOf(evalYear - 1, evalYear, evalYear + 1)) {
                val win = CelebrationCalendarMath.resolveWindowForYear(event, y, effectiveTz) ?: continue
                if (evalNowMs in win.startLocalEpochMs until win.endLocalEpochMs) {
                    matchedWindows.add(win)
                    break
                }
            }
        }

        // Priority collision resolution: highest priority becomes primary full theme; others stay as secondary greetings
        val sortedWindows = matchedWindows.sortedWith(
            compareByDescending<ResolvedCelebrationWindow> { it.event.priority }
                .thenByDescending { if (it.event.countryIso.equals(effectiveCountry, ignoreCase = true)) 1 else 0 }
        )
        val primaryWindow = sortedWindows.firstOrNull()
        val secondary = if (sortedWindows.size > 1) sortedWindows.drop(1) else emptyList()

        // Automatic Theme & Original Logo Restoration when no holiday is active or user disabled holiday themes!
        val resolvedThemeId = when {
            prefsObj.previewThemeOverride != null -> prefsObj.previewThemeOverride
            !prefsObj.holidayThemesEnabled -> CelebrationThemeId.DEFAULT
            primaryWindow != null -> primaryWindow.event.themeId
            else -> CelebrationThemeId.DEFAULT
        }
        val resolvedLogoId = when {
            prefsObj.previewThemeOverride != null -> prefsObj.previewThemeOverride
            !prefsObj.holidayThemesEnabled -> CelebrationThemeId.DEFAULT
            primaryWindow != null -> primaryWindow.event.seasonalLogoId
            else -> CelebrationThemeId.DEFAULT
        }

        val personalizedName = resolvePersonalizedName(currentUserSnapshot, sim)

        // Trusted server time evaluation for Free Celebration Access promotions (NEVER fooled by device clock!)
        val trustedNow = getTrustedServerNowMs()
        val activePromo = evaluateActivePromotion(
            countryIso = effectiveCountry,
            trustedNowMs = if (sim.enabled) evalNowMs else trustedNow,
            isSimulation = sim.enabled,
            activeWindow = primaryWindow
        )

        // Smart New User / Returning User & Welcome Popup gating (no repeated popups!)
        var isFirstTime = false
        var isReturning = false
        var showWelcome = false
        var pendingThanks: SuperThanksMilestone? = null

        if (appCtx != null) {
            val sp = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val sessions = sp.getInt(KEY_SESSION_COUNT, 1)
            val firstSeenMs = sp.getLong(KEY_FIRST_SEEN_MS, System.currentTimeMillis())
            isFirstTime = sessions <= 1
            isReturning = sessions > 1

            val shownWelcomes = sp.getStringSet(KEY_SHOWN_WELCOMES, emptySet())?.toSet() ?: emptySet()
            val welcomeKey = if (primaryWindow != null) {
                "holiday_${primaryWindow.event.id}_${primaryWindow.officialDateIso}"
            } else {
                "welcome_initial_${currentUserSnapshot?.email?.lowercase(Locale.US)?.ifBlank { "guest" } ?: "guest"}"
            }

            showWelcome = prefsObj.greetingPopupsEnabled && (
                sim.enabled ||
                    (primaryWindow != null && !shownWelcomes.contains(welcomeKey)) ||
                    (isFirstTime && !shownWelcomes.contains(welcomeKey))
                )

            // Super Thanks milestone evaluation (never overlaps with active welcome popup!)
            if (prefsObj.superThanksEnabled && !showWelcome && !sim.enabled) {
                val daysUsed = ((System.currentTimeMillis() - firstSeenMs) / 86_400_000L).toInt().coerceAtLeast(0)
                val shownThanks = sp.getStringSet(KEY_SHOWN_SUPER_THANKS, emptySet())?.toSet() ?: emptySet()
                pendingThanks = SuperThanksMilestone.entries
                    .filter { it != SuperThanksMilestone.FIRST_USE && daysUsed >= it.minDaysSinceFirstUse && !shownThanks.contains(it.key) }
                    .maxByOrNull { it.minDaysSinceFirstUse }
            }
        }

        val nowWallMs = System.currentTimeMillis()
        val candidate = cur.copy(
            activeWindow = primaryWindow,
            secondaryWindows = secondary,
            effectiveThemeId = resolvedThemeId,
            effectiveLogoId = resolvedLogoId,
            personalizedUserName = personalizedName,
            isFirstTimeVisitor = isFirstTime,
            isReturningUser = isReturning,
            activePromotion = activePromo,
            trustedServerTimeSynced = trustedNow != null,
            trustedServerOffsetMs = if (trustedNow != null) trustedNow - nowWallMs else 0L,
            shouldShowWelcomePopup = showWelcome,
            pendingSuperThanks = pendingThanks,
            allEventsCount = eventsPool.size,
            lastEvaluatedAtMs = nowWallMs
        )
        // Skip redundant emissions when nothing meaningful changed so 60s ticks trigger 0 Compose recompositions
        val hasMeaningfulChange = candidate.copy(
            trustedServerOffsetMs = cur.trustedServerOffsetMs,
            lastEvaluatedAtMs = cur.lastEvaluatedAtMs
        ) != cur
        if (hasMeaningfulChange || cur.lastEvaluatedAtMs == 0L) {
            _state.value = candidate
        }
    }

    /**
     * Evaluates temporary free-access promotional entitlements.
     * Enforces trusted server time in production — if server time is unavailable or promotion has expired,
     * returns null immediately so normal payment/subscription rules remain strictly enforced.
     */
    private fun evaluateActivePromotion(
        countryIso: String,
        trustedNowMs: Long?,
        isSimulation: Boolean,
        activeWindow: ResolvedCelebrationWindow?
    ): CelebrationFreeAccessPromo? {
        val now = trustedNowMs ?: return null // Offline without trusted server time -> do NOT grant unprotected free access!
        val activeCustom = _promotions.value.firstOrNull { promo ->
            promo.enabled && promo.appliesToCountry(countryIso) && promo.isActiveAt(now)
        }
        if (activeCustom != null) return activeCustom

        val eventPromo = activeWindow?.event?.freeAccessPromo
        if (eventPromo != null && eventPromo.enabled && eventPromo.appliesToCountry(countryIso)) {
            val start = if (eventPromo.startEpochMs > 0L) eventPromo.startEpochMs else activeWindow.startLocalEpochMs
            val end = if (eventPromo.endEpochMs > 0L) eventPromo.endEpochMs else activeWindow.endLocalEpochMs
            if (now in start until end) {
                return eventPromo.copy(startEpochMs = start, endEpochMs = end)
            }
        }

        if (isSimulation && activeWindow != null) {
            // Preview-only simulated promotion (never persisted or published!)
            return CelebrationFreeAccessPromo(
                promoId = "sim_preview_${activeWindow.event.id}",
                title = "${activeWindow.event.name} Celebration Free Preview",
                countries = setOf(countryIso),
                categories = setOf("movies", "series", "live_tv"),
                unlockLiveChannels = true,
                startEpochMs = activeWindow.startLocalEpochMs,
                endEpochMs = activeWindow.endLocalEpochMs,
                enabled = true,
                authorizedScopeNote = "Testing Simulator Preview Only (Not Published)"
            )
        }
        return null
    }

    /**
     * True whenever today falls inside an active real public/cultural holiday window
     * in NeliGlobalHolidayCatalog (never triggered by preview simulation mode).
     */
    fun isHolidayTodayForUser(): Boolean {
        val cur = _state.value
        if (cur.simulation.enabled) return false
        return cur.activeWindow != null
    }

    /**
     * Authoritative check wired into NeliAdminManager.isChannelLockedForUser & MediaDetailScreen.
     * Grants free Live TV access on real holidays and active celebration promotions,
     * and automatically re-locks when the holiday/promo ends.
     */
    fun hasActiveCelebrationFreeAccessForChannel(channelId: String): Boolean {
        val cur = _state.value
        if (cur.simulation.enabled) return false // Preview simulator NEVER unlocks real production gates!
        // On official public/cultural holidays, Live TV channels (including Azam) unlock FREE automatically
        if (cur.activeWindow != null) return true
        val promo = cur.activePromotion ?: return false
        val trustedNow = getTrustedServerNowMs() ?: return false
        if (!promo.isActiveAt(trustedNow)) {
            // Auto-expire immediately!
            evaluateNow()
            return false
        }
        if (!promo.appliesToCountry(cur.profile.confirmedCountryIso)) return false
        return promo.unlockLiveChannels ||
            promo.categories.any { it.equals("live_tv", ignoreCase = true) } ||
            promo.contentIds.contains(channelId)
    }

    fun hasActiveCelebrationFreeAccessForMedia(media: MediaContent): Boolean {
        val cur = _state.value
        val promo = cur.activePromotion ?: return false
        if (!cur.simulation.enabled) {
            val trustedNow = getTrustedServerNowMs() ?: return false
            if (!promo.isActiveAt(trustedNow)) {
                evaluateNow()
                return false
            }
        }
        if (!promo.appliesToCountry(if (cur.simulation.enabled) cur.simulation.countryIso else cur.profile.confirmedCountryIso)) {
            return false
        }
        if (promo.contentIds.isNotEmpty()) {
            return promo.contentIds.contains(media.id)
        }
        if (promo.categories.isEmpty()) return true
        return promo.categories.any { cat ->
            when (cat.lowercase(Locale.US)) {
                "all", "movies" -> !media.isSeries
                "series" -> media.isSeries
                "swahili" -> media.hasSwahiliBadge
                else -> media.genre.contains(cat, ignoreCase = true)
            }
        }
    }

    fun markWelcomePopupDismissed(context: Context) {
        val appCtx = context.applicationContext
        val cur = _state.value
        if (!cur.simulation.enabled) {
            val sp = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val existing = sp.getStringSet(KEY_SHOWN_WELCOMES, emptySet())?.toMutableSet() ?: mutableSetOf()
            val key = if (cur.activeWindow != null) {
                "holiday_${cur.activeWindow.event.id}_${cur.activeWindow.officialDateIso}"
            } else {
                "welcome_initial_${currentUserSnapshot?.email?.lowercase(Locale.US)?.ifBlank { "guest" } ?: "guest"}"
            }
            existing.add(key)
            sp.edit().putStringSet(KEY_SHOWN_WELCOMES, existing).apply()
        }
        _state.value = cur.copy(shouldShowWelcomePopup = false)
    }

    fun markSuperThanksDismissed(context: Context, milestone: SuperThanksMilestone) {
        val appCtx = context.applicationContext
        val sp = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val existing = sp.getStringSet(KEY_SHOWN_SUPER_THANKS, emptySet())?.toMutableSet() ?: mutableSetOf()
        existing.add(milestone.key)
        sp.edit().putStringSet(KEY_SHOWN_SUPER_THANKS, existing).apply()
        _state.value = _state.value.copy(pendingSuperThanks = null)
    }

    /**
     * Occasion-Based Movie & Series Recommendations using REAL NeliPlay catalog titles only.
     * Never invents fake titles or unavailable content.
     */
    fun getOccasionRecommendations(
        catalog: List<MediaContent> = MediaContentRepository.mediaCatalog.value,
        limit: Int = 6
    ): List<MediaContent> {
        val playable = catalog.filter { it.published && !it.isAdultContent && it.hasPlayableStream }
        if (playable.isEmpty()) return emptyList()

        val catKey = _state.value.activeWindow?.event?.recommendationCategory?.lowercase(Locale.US) ?: "popular"
        val scored = playable.map { m ->
            val hay = "${m.title} ${m.genre} ${m.synopsis} ${m.productionCountries.joinToString(" ")} ${m.originalLanguage}".lowercase(Locale.US)
            var score = if (m.isTrending) 20 else 0
            if (m.posterUrl.isNotBlank()) score += 15
            when (catKey) {
                "christmas" -> {
                    if (hay.contains("christmas") || hay.contains("santa") || hay.contains("holiday") || hay.contains("winter")) score += 120
                    if (hay.contains("family") || hay.contains("animation") || hay.contains("comedy") || m.isKids) score += 60
                }
                "new_year" -> {
                    if (hay.contains("action") || hay.contains("comedy") || hay.contains("adventure")) score += 60
                    if (m.releaseYear.contains("2025") || m.releaseYear.contains("2026")) score += 45
                }
                "eid" -> {
                    if (hay.contains("family") || hay.contains("drama") || hay.contains("comedy")) score += 65
                    if (m.hasSwahiliBadge) score += 35
                }
                "easter" -> {
                    if (hay.contains("faith") || hay.contains("hope") || hay.contains("family") || hay.contains("animation")) score += 75
                }
                "tanzania", "african" -> {
                    if (m.hasSwahiliBadge || hay.contains("tanzania") || hay.contains("bongo") || hay.contains("swahili") || hay.contains("africa")) score += 110
                }
                "romance" -> {
                    if (hay.contains("romance") || hay.contains("love") || hay.contains("drama")) score += 90
                }
                "diwali" -> {
                    if (hay.contains("india") || hay.contains("bollywood") || hay.contains("family") || hay.contains("drama")) score += 90
                }
                "lunar_new_year" -> {
                    if (hay.contains("china") || hay.contains("martial") || hay.contains("fantasy") || hay.contains("action")) score += 85
                }
                else -> {
                    if (hay.contains("family") || hay.contains("comedy") || hay.contains("action")) score += 40
                }
            }
            m to score
        }

        return scored
            .sortedWith(compareByDescending<Pair<MediaContent, Int>> { it.second }.thenByDescending { it.first.viewsCount })
            .map { it.first }
            .distinctBy { it.id }
            .take(limit)
    }

    // ── USER PREFERENCES & PREVIEW CONTROLS ─────────────────────────────────

    fun updatePreferences(context: Context, transform: (CelebrationUserPreferences) -> CelebrationUserPreferences) {
        val appCtx = context.applicationContext
        val updated = transform(_state.value.preferences)
        appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_PREFS_THEMES, updated.holidayThemesEnabled)
            .putBoolean(KEY_PREFS_ANIMATIONS, updated.festiveAnimationsEnabled)
            .putBoolean(KEY_PREFS_POPUPS, updated.greetingPopupsEnabled)
            .putBoolean(KEY_PREFS_LOCK_NOTIFS, updated.largeLockScreenNotificationsEnabled)
            .putBoolean(KEY_PREFS_RECS, updated.movieRecommendationsEnabled)
            .putBoolean(KEY_PREFS_FREE_ACCESS, updated.freeCelebrationAnnouncementsEnabled)
            .putBoolean(KEY_PREFS_SUPER_THANKS, updated.superThanksEnabled)
            .putInt(KEY_PREFS_TV_TIMER, updated.tvPopupAutoDismissSeconds.coerceIn(0, 60))
            .apply()
        _state.value = _state.value.copy(preferences = updated)
        evaluateNow(appCtx)
    }

    fun setThemePreview(context: Context, themeId: CelebrationThemeId?) {
        updatePreferences(context) { it.copy(previewThemeOverride = themeId) }
    }

    fun restoreOriginalAppearance(context: Context) {
        _state.value = _state.value.copy(
            simulation = CelebrationSimulationConfig(enabled = false)
        )
        updatePreferences(context) { it.copy(previewThemeOverride = null) }
    }

    private fun loadPreferencesFromDisk(prefs: android.content.SharedPreferences) {
        val loaded = CelebrationUserPreferences(
            holidayThemesEnabled = prefs.getBoolean(KEY_PREFS_THEMES, true),
            festiveAnimationsEnabled = prefs.getBoolean(KEY_PREFS_ANIMATIONS, true),
            greetingPopupsEnabled = prefs.getBoolean(KEY_PREFS_POPUPS, true),
            largeLockScreenNotificationsEnabled = prefs.getBoolean(KEY_PREFS_LOCK_NOTIFS, true),
            movieRecommendationsEnabled = prefs.getBoolean(KEY_PREFS_RECS, true),
            freeCelebrationAnnouncementsEnabled = prefs.getBoolean(KEY_PREFS_FREE_ACCESS, true),
            superThanksEnabled = prefs.getBoolean(KEY_PREFS_SUPER_THANKS, true),
            tvPopupAutoDismissSeconds = prefs.getInt(KEY_PREFS_TV_TIMER, 14)
        )
        _state.value = _state.value.copy(preferences = loaded)
    }

    // ── ADMIN CELEBRATION STUDIO & ISOLATED TESTING SIMULATOR ───────────────

    fun isAuthorizedAdmin(): Boolean {
        return NeliAdminManager.isAdminSessionActive.value || NeliAdminManager.isAdminUser(currentUserSnapshot)
    }

    private fun appendAudit(action: String) {
        val actor = currentUserSnapshot?.email?.ifBlank { "admin" } ?: "admin"
        val entry = "[${java.text.SimpleDateFormat("HH:mm:ss", Locale.US).format(java.util.Date())}] $actor: $action"
        _auditLog.value = (listOf(entry) + _auditLog.value).take(40)
    }

    fun adminToggleEventActive(context: Context, eventId: String, active: Boolean): Boolean {
        if (!isAuthorizedAdmin()) return false
        val appCtx = context.applicationContext
        val prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val disabled = prefs.getStringSet(KEY_DISABLED_EVENT_IDS, emptySet())?.toMutableSet() ?: mutableSetOf()
        if (active) disabled.remove(eventId) else disabled.add(eventId)
        prefs.edit().putStringSet(KEY_DISABLED_EVENT_IDS, disabled).apply()
        loadCachedAdminOverrides(prefs)
        appendAudit("${if (active) "Enabled" else "Disabled"} holiday '$eventId'")
        evaluateNow(appCtx)
        return true
    }

    fun adminUpdateEventOverride(
        context: Context,
        eventId: String,
        priority: Int? = null,
        moonSightingOffsetDays: Int? = null,
        month: Int? = null,
        day: Int? = null
    ): Boolean {
        if (!isAuthorizedAdmin()) return false
        val appCtx = context.applicationContext
        val prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val root = runCatching { JSONObject(prefs.getString(KEY_EVENT_OVERRIDES_JSON, "{}").orEmpty()) }
            .getOrDefault(JSONObject())
        val obj = root.optJSONObject(eventId) ?: JSONObject()
        if (priority != null) obj.put("priority", priority.coerceIn(1, 100))
        if (moonSightingOffsetDays != null) obj.put("moonOffset", moonSightingOffsetDays.coerceIn(-2, 2))
        if (month != null) obj.put("month", month.coerceIn(1, 12))
        if (day != null) obj.put("day", day.coerceIn(1, 31))
        root.put(eventId, obj)
        prefs.edit().putString(KEY_EVENT_OVERRIDES_JSON, root.toString()).apply()
        loadCachedAdminOverrides(prefs)
        appendAudit("Updated holiday '$eventId' overrides")
        evaluateNow(appCtx)
        return true
    }

    fun adminAddCustomHoliday(context: Context, event: CelebrationEvent): Boolean {
        if (!isAuthorizedAdmin()) return false
        val appCtx = context.applicationContext
        val prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val arr = runCatching { JSONArray(prefs.getString(KEY_CUSTOM_EVENTS_JSON, "[]").orEmpty()) }
            .getOrDefault(JSONArray())
        val obj = JSONObject().apply {
            put("id", event.id)
            put("name", event.name)
            put("countryIso", event.countryIso.uppercase(Locale.US))
            put("regionCode", event.regionCode.uppercase(Locale.US))
            put("category", event.category.name)
            put("month", event.month)
            put("day", event.day)
            put("durationDays", event.durationDays)
            put("priority", event.priority)
            put("themeId", event.themeId.key)
            put("greetingTitle", event.greetingTitleTemplate)
            put("greetingBody", event.greetingBody)
        }
        arr.put(obj)
        prefs.edit().putString(KEY_CUSTOM_EVENTS_JSON, arr.toString()).apply()
        loadCachedAdminOverrides(prefs)
        appendAudit("Added holiday '${event.name}' (${event.countryIso})")
        evaluateNow(appCtx)
        return true
    }

    fun adminUpsertPromotion(context: Context, promo: CelebrationFreeAccessPromo): Boolean {
        if (!isAuthorizedAdmin()) return false
        val appCtx = context.applicationContext
        val updated = (_promotions.value.filterNot { it.promoId == promo.promoId } + promo)
        savePromotions(appCtx, updated)
        appendAudit("Saved free-access promotion '${promo.title}' (expires ${promo.endEpochMs})")
        evaluateNow(appCtx)
        return true
    }

    fun adminTerminatePromotion(context: Context, promoId: String): Boolean {
        if (!isAuthorizedAdmin()) return false
        val appCtx = context.applicationContext
        val updated = _promotions.value.map {
            if (it.promoId == promoId) it.copy(enabled = false, endEpochMs = System.currentTimeMillis() - 1000L) else it
        }
        savePromotions(appCtx, updated)
        appendAudit("Terminated promotion '$promoId' — normal access restored")
        evaluateNow(appCtx)
        return true
    }

    /**
     * Testing Simulator (Preview Mode ONLY — never alters real promotions or real device date!).
     */
    fun applySimulation(context: Context, config: CelebrationSimulationConfig) {
        _state.value = _state.value.copy(simulation = config)
        evaluateNow(context.applicationContext)
    }

    fun stopSimulation(context: Context) {
        _state.value = _state.value.copy(simulation = CelebrationSimulationConfig(enabled = false))
        evaluateNow(context.applicationContext)
    }

    // ── PENDING CATCH-UP & NOTIFICATION DEDUPLICATION ───────────────────────

    fun hasDeliveredNotification(context: Context, deliveryKey: String): Boolean {
        val set = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getStringSet(KEY_DELIVERED_NOTIFS, emptySet()) ?: emptySet()
        return set.contains(deliveryKey)
    }

    fun markNotificationDelivered(context: Context, deliveryKey: String) {
        val sp = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val set = sp.getStringSet(KEY_DELIVERED_NOTIFS, emptySet())?.toMutableSet() ?: mutableSetOf()
        set.add(deliveryKey)
        sp.edit().putStringSet(KEY_DELIVERED_NOTIFS, set).apply()
    }

    fun enqueuePendingCatchUpNotification(context: Context, item: PendingCelebrationNotification) {
        val sp = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val obj = JSONObject().apply {
            put("deliveryKey", item.deliveryKey)
            put("eventId", item.eventId)
            put("holidayName", item.holidayName)
            put("themeId", item.themeId.key)
            put("greetingTitle", item.greetingTitle)
            put("greetingBody", item.greetingBody)
            put("recommendedMediaId", item.recommendedMediaId)
            put("recommendedMediaTitle", item.recommendedMediaTitle)
            put("recommendedPosterUrl", item.recommendedPosterUrl)
            put("hasFreeAccess", item.hasFreeAccess)
            put("expiresAtMs", item.expiresAtMs)
        }
        sp.edit().putString(KEY_PENDING_CATCHUP_JSON, obj.toString()).apply()
    }

    fun deliverCatchUpIfRelevant(context: Context) {
        val appCtx = context.applicationContext
        val cur = _state.value
        if (!cur.preferences.largeLockScreenNotificationsEnabled) return
        val sp = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val raw = sp.getString(KEY_PENDING_CATCHUP_JSON, "").orEmpty()
        if (raw.isNotBlank()) {
            val parsed = runCatching { JSONObject(raw) }.getOrNull()
            if (parsed != null) {
                val expires = parsed.optLong("expiresAtMs", 0L)
                val key = parsed.optString("deliveryKey", "")
                // Clear pending queue entry immediately
                sp.edit().remove(KEY_PENDING_CATCHUP_JSON).apply()
                if (System.currentTimeMillis() < expires && key.isNotBlank() && !hasDeliveredNotification(appCtx, key)) {
                    NeliCelebrationNotificationManager.showCelebrationNotification(
                        context = appCtx,
                        deliveryKey = key,
                        holidayName = parsed.optString("holidayName", "Celebration"),
                        themeId = CelebrationThemeId.fromKey(parsed.optString("themeId")),
                        greetingTitle = parsed.optString("greetingTitle", "Special Celebration!"),
                        greetingBody = parsed.optString("greetingBody", ""),
                        recommendedMedia = null,
                        overrideMediaId = parsed.optString("recommendedMediaId"),
                        overrideMediaTitle = parsed.optString("recommendedMediaTitle"),
                        overridePosterUrl = parsed.optString("recommendedPosterUrl"),
                        isFreeToday = parsed.optBoolean("hasFreeAccess", false)
                    )
                    return
                }
            }
        }

        // Also deliver for today's active holiday if not yet sent (e.g. phone was powered off overnight!)
        val win = cur.activeWindow ?: return
        val deliveryKey = "cel_notif_${win.event.id}_${win.officialDateIso}"
        if (System.currentTimeMillis() < win.endLocalEpochMs && !hasDeliveredNotification(appCtx, deliveryKey)) {
            val rec = if (cur.preferences.movieRecommendationsEnabled) {
                getOccasionRecommendations(limit = 1).firstOrNull()
            } else null
            NeliCelebrationNotificationManager.showCelebrationNotification(
                context = appCtx,
                deliveryKey = deliveryKey,
                holidayName = win.event.name,
                themeId = win.event.themeId,
                greetingTitle = formatGreetingTitle(win.event, cur.personalizedUserName),
                greetingBody = win.event.greetingBody,
                recommendedMedia = rec,
                isFreeToday = cur.activePromotion != null
            )
        }
    }

    // ── PERSISTENCE & REMOTE SYNC ───────────────────────────────────────────

    private fun loadCachedAdminOverrides(prefs: android.content.SharedPreferences) {
        val disabled = prefs.getStringSet(KEY_DISABLED_EVENT_IDS, emptySet()) ?: emptySet()
        val overrides = runCatching { JSONObject(prefs.getString(KEY_EVENT_OVERRIDES_JSON, "{}").orEmpty()) }
            .getOrDefault(JSONObject())

        val base = NeliGlobalHolidayCatalog.builtInEvents.map { ev ->
            val ov = overrides.optJSONObject(ev.id)
            ev.copy(
                isActive = !disabled.contains(ev.id),
                priority = ov?.optInt("priority", ev.priority) ?: ev.priority,
                moonSightingOffsetDays = ov?.optInt("moonOffset", ev.moonSightingOffsetDays) ?: ev.moonSightingOffsetDays,
                month = ov?.optInt("month", ev.month) ?: ev.month,
                day = ov?.optInt("day", ev.day) ?: ev.day
            )
        }

        val customArr = runCatching { JSONArray(prefs.getString(KEY_CUSTOM_EVENTS_JSON, "[]").orEmpty()) }
            .getOrDefault(JSONArray())
        val customList = mutableListOf<CelebrationEvent>()
        for (i in 0 until customArr.length()) {
            val o = customArr.optJSONObject(i) ?: continue
            val id = o.optString("id").ifBlank { continue }
            customList.add(
                CelebrationEvent(
                    id = id,
                    name = o.optString("name", "Special Holiday"),
                    countryIso = o.optString("countryIso", "GLOBAL"),
                    regionCode = o.optString("regionCode", ""),
                    category = runCatching { CelebrationCategory.valueOf(o.optString("category")) }
                        .getOrDefault(CelebrationCategory.NATIONAL),
                    ruleType = HolidayDateRuleType.FIXED_MMDD,
                    month = o.optInt("month", 1),
                    day = o.optInt("day", 1),
                    durationDays = o.optInt("durationDays", 1),
                    priority = o.optInt("priority", 80),
                    themeId = CelebrationThemeId.fromKey(o.optString("themeId")),
                    greetingTitleTemplate = o.optString("greetingTitle", "Happy Celebration, {name}!"),
                    greetingBody = o.optString("greetingBody", "Celebrating with you on NeliPlay."),
                    isActive = !disabled.contains(id),
                    dataSource = "admin_studio"
                )
            )
        }
        _allEvents.value = base + customList
    }

    private fun savePromotions(context: Context, list: List<CelebrationFreeAccessPromo>) {
        val arr = JSONArray()
        list.forEach { p ->
            arr.put(
                JSONObject().apply {
                    put("promoId", p.promoId)
                    put("title", p.title)
                    put("countries", JSONArray(p.countries.toList()))
                    put("contentIds", JSONArray(p.contentIds.toList()))
                    put("categories", JSONArray(p.categories.toList()))
                    put("unlockLiveChannels", p.unlockLiveChannels)
                    put("startEpochMs", p.startEpochMs)
                    put("endEpochMs", p.endEpochMs)
                    put("enabled", p.enabled)
                }
            )
        }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_PROMOTIONS_JSON, arr.toString())
            .apply()
        _promotions.value = list
    }

    private fun loadCachedPromotions(prefs: android.content.SharedPreferences) {
        val raw = prefs.getString(KEY_PROMOTIONS_JSON, "[]").orEmpty()
        val arr = runCatching { JSONArray(raw) }.getOrDefault(JSONArray())
        val parsed = mutableListOf<CelebrationFreeAccessPromo>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val countries = mutableSetOf<String>()
            o.optJSONArray("countries")?.let { ca ->
                for (j in 0 until ca.length()) countries.add(ca.optString(j))
            }
            val contentIds = mutableSetOf<String>()
            o.optJSONArray("contentIds")?.let { ca ->
                for (j in 0 until ca.length()) contentIds.add(ca.optString(j))
            }
            val categories = mutableSetOf<String>()
            o.optJSONArray("categories")?.let { ca ->
                for (j in 0 until ca.length()) categories.add(ca.optString(j))
            }
            parsed.add(
                CelebrationFreeAccessPromo(
                    promoId = o.optString("promoId"),
                    title = o.optString("title"),
                    countries = countries,
                    contentIds = contentIds,
                    categories = categories,
                    unlockLiveChannels = o.optBoolean("unlockLiveChannels", false),
                    startEpochMs = o.optLong("startEpochMs", 0L),
                    endEpochMs = o.optLong("endEpochMs", 0L),
                    enabled = o.optBoolean("enabled", true)
                )
            )
        }
        _promotions.value = parsed
    }

    /**
     * Optional remote sync from NeliPlay's existing Firebase Realtime Database (`neliplay_celebrations/promotions.json`).
     * Validates payload strictly; safely falls back to offline cache when offline.
     */
    private fun syncRemoteCalendarAndPromotions(context: Context) {
        try {
            val conn = (URL("$FIREBASE_RTDB_BASE/neliplay_celebrations/promotions.json").openConnection() as HttpURLConnection).apply {
                connectTimeout = 5000
                readTimeout = 5000
                requestMethod = "GET"
            }
            if (conn.responseCode == 200) {
                val body = conn.inputStream.bufferedReader().use { it.readText() }.trim()
                if (body.startsWith("{") || body.startsWith("[")) {
                    val parsedList = mutableListOf<CelebrationFreeAccessPromo>()
                    if (body.startsWith("[")) {
                        val arr = JSONArray(body)
                        for (i in 0 until arr.length()) {
                            parseRemotePromo(arr.optJSONObject(i))?.let { parsedList.add(it) }
                        }
                    } else {
                        val obj = JSONObject(body)
                        val keys = obj.keys()
                        while (keys.hasNext()) {
                            val k = keys.next()
                            parseRemotePromo(obj.optJSONObject(k), k)?.let { parsedList.add(it) }
                        }
                    }
                    if (parsedList.isNotEmpty()) {
                        val merged = (_promotions.value.filterNot { local ->
                            parsedList.any { it.promoId == local.promoId }
                        } + parsedList)
                        savePromotions(context, merged)
                    }
                }
            }
            conn.disconnect()
        } catch (_: Exception) {
            // Offline-first: keep cached promotions safely
        }
    }

    private fun parseRemotePromo(o: JSONObject?, fallbackId: String = ""): CelebrationFreeAccessPromo? {
        if (o == null) return null
        val id = o.optString("promoId").ifBlank { fallbackId }.ifBlank { return null }
        val start = o.optLong("startEpochMs", 0L)
        val end = o.optLong("endEpochMs", 0L)
        if (start <= 0L || end <= start) return null
        val countries = mutableSetOf<String>()
        o.optJSONArray("countries")?.let { a -> for (i in 0 until a.length()) countries.add(a.optString(i)) }
        val categories = mutableSetOf<String>()
        o.optJSONArray("categories")?.let { a -> for (i in 0 until a.length()) categories.add(a.optString(i)) }
        val contentIds = mutableSetOf<String>()
        o.optJSONArray("contentIds")?.let { a -> for (i in 0 until a.length()) contentIds.add(a.optString(i)) }
        return CelebrationFreeAccessPromo(
            promoId = id,
            title = o.optString("title", "Celebration Free Access"),
            countries = countries,
            contentIds = contentIds,
            categories = categories,
            unlockLiveChannels = o.optBoolean("unlockLiveChannels", false),
            startEpochMs = start,
            endEpochMs = end,
            enabled = o.optBoolean("enabled", true)
        )
    }
}
