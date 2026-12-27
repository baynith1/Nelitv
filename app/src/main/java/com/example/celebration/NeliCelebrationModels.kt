package com.example.celebration

import java.util.Calendar
import java.util.TimeZone

/**
 * NELIPLAY GLOBAL CELEBRATION ENGINE — Data Models, Calendar Accuracy & Visual Specs
 * Tagline: Every Country. Every Celebration. One NeliPlay.
 */
enum class CelebrationCategory(val displayName: String) {
    INTERNATIONAL("International"),
    CHRISTIAN("Christian"),
    ISLAMIC("Islamic"),
    NATIONAL("National"),
    CULTURAL("Cultural"),
    REGIONAL("Regional")
}

enum class CelebrationThemeId(
    val key: String,
    val displayName: String,
    val accentHex: Long,
    val secondaryHex: Long,
    val bannerStartHex: Long,
    val bannerEndHex: Long,
    val badgeLabel: String
) {
    DEFAULT(
        key = "default",
        displayName = "Original NeliPlay",
        accentHex = 0xFFFF2E7E,
        secondaryHex = 0xFFFF6B00,
        bannerStartHex = 0xFF0A1022,
        bannerEndHex = 0xFF151C36,
        badgeLabel = "NeliPlay"
    ),
    CHRISTMAS(
        key = "christmas",
        displayName = "Christmas",
        accentHex = 0xFFE11D48,
        secondaryHex = 0xFF16A34A,
        bannerStartHex = 0xFF091B3A,
        bannerEndHex = 0xFF1E3A5F,
        badgeLabel = "Christmas Special"
    ),
    NEW_YEAR(
        key = "new_year",
        displayName = "New Year",
        accentHex = 0xFFF59E0B,
        secondaryHex = 0xFFFDE047,
        bannerStartHex = 0xFF120B26,
        bannerEndHex = 0xFF2B1B4D,
        badgeLabel = "Happy New Year"
    ),
    EID(
        key = "eid",
        displayName = "Eid Mubarak",
        accentHex = 0xFF10B981,
        secondaryHex = 0xFFFBBF24,
        bannerStartHex = 0xFF05241C,
        bannerEndHex = 0xFF0C4A38,
        badgeLabel = "Eid Celebration"
    ),
    MAULID(
        key = "maulid",
        displayName = "Maulid Nabi",
        accentHex = 0xFF16A34A,
        secondaryHex = 0xFFFACC15,
        bannerStartHex = 0xFF042619,
        bannerEndHex = 0xFF0A472E,
        badgeLabel = "Maulid Mubarak"
    ),
    EASTER(
        key = "easter",
        displayName = "Easter",
        accentHex = 0xFFA855F7,
        secondaryHex = 0xFFF59E0B,
        bannerStartHex = 0xFF28164A,
        bannerEndHex = 0xFF5B2C6F,
        badgeLabel = "Happy Easter"
    ),
    VALENTINE(
        key = "valentine",
        displayName = "Valentine's Day",
        accentHex = 0xFFEC4899,
        secondaryHex = 0xFFE11D48,
        bannerStartHex = 0xFF3A091B,
        bannerEndHex = 0xFF6B0F2E,
        badgeLabel = "Valentine's Special"
    ),
    TANZANIA_INDEPENDENCE(
        key = "tanzania_independence",
        displayName = "Tanzania Independence",
        accentHex = 0xFF1EB53A,
        secondaryHex = 0xFF00A3DD,
        bannerStartHex = 0xFF062538,
        bannerEndHex = 0xFF0B3B28,
        badgeLabel = "Tanzania Day"
    ),
    KENYA_NATIONAL(
        key = "kenya_national",
        displayName = "Kenya Celebration",
        accentHex = 0xFFBB0000,
        secondaryHex = 0xFF006600,
        bannerStartHex = 0xFF1F0A0A,
        bannerEndHex = 0xFF0A2E14,
        badgeLabel = "Kenya Celebration"
    ),
    UGANDA_INDEPENDENCE(
        key = "uganda_independence",
        displayName = "Uganda Independence",
        accentHex = 0xFFFCDC04,
        secondaryHex = 0xFFD90000,
        bannerStartHex = 0xFF291704,
        bannerEndHex = 0xFF3E1008,
        badgeLabel = "Uganda Day"
    ),
    DIWALI(
        key = "diwali",
        displayName = "Diwali",
        accentHex = 0xFFF97316,
        secondaryHex = 0xFFA855F7,
        bannerStartHex = 0xFF2A0C3B,
        bannerEndHex = 0xFF5C1D24,
        badgeLabel = "Festival of Lights"
    ),
    CHINESE_NEW_YEAR(
        key = "chinese_new_year",
        displayName = "Lunar New Year",
        accentHex = 0xFFDC2626,
        secondaryHex = 0xFFFACC15,
        bannerStartHex = 0xFF3B0808,
        bannerEndHex = 0xFF6B140C,
        badgeLabel = "Lunar New Year"
    ),
    THANKSGIVING(
        key = "thanksgiving",
        displayName = "Thanksgiving",
        accentHex = 0xFFD97706,
        secondaryHex = 0xFFEA580C,
        bannerStartHex = 0xFF2E1505,
        bannerEndHex = 0xFF54280B,
        badgeLabel = "Thanksgiving"
    ),
    AFRICA_DAY(
        key = "africa_day",
        displayName = "Africa Day",
        accentHex = 0xFF22C55E,
        secondaryHex = 0xFFF59E0B,
        bannerStartHex = 0xFF1B1F09,
        bannerEndHex = 0xFF0D331B,
        badgeLabel = "Africa Day"
    ),
    NATIONAL_DAY(
        key = "national_day",
        displayName = "National Celebration",
        accentHex = 0xFF3B82F6,
        secondaryHex = 0xFFF59E0B,
        bannerStartHex = 0xFF0C1E42,
        bannerEndHex = 0xFF1D3557,
        badgeLabel = "National Day"
    );

    companion object {
        fun fromKey(key: String?): CelebrationThemeId {
            return entries.firstOrNull { it.key.equals(key?.trim(), ignoreCase = true) } ?: DEFAULT
        }
    }
}

enum class HolidayDateRuleType {
    FIXED_MMDD,
    EASTER_OFFSET,
    US_THANKSGIVING,
    CA_THANKSGIVING,
    LUNAR_TABLE_YYYY_MMDD,
    EXACT_YYYY_MMDD
}

data class CelebrationFreeAccessPromo(
    val promoId: String,
    val title: String,
    val countries: Set<String> = emptySet(), // empty or "GLOBAL" = worldwide
    val contentIds: Set<String> = emptySet(), // empty = eligible category/live channels
    val categories: Set<String> = emptySet(), // e.g. "movies", "series", "live_tv", "swahili"
    val unlockLiveChannels: Boolean = false,
    val startEpochMs: Long = 0L,
    val endEpochMs: Long = 0L,
    val enabled: Boolean = true,
    val authorizedScopeNote: String = "NeliPlay promotional entitlement (server-time enforced)"
) {
    fun appliesToCountry(countryIso: String): Boolean {
        if (countries.isEmpty() || countries.any { it.equals("GLOBAL", ignoreCase = true) }) return true
        return countries.any { it.equals(countryIso, ignoreCase = true) }
    }

    fun isActiveAt(trustedNowMs: Long): Boolean {
        if (!enabled) return false
        if (startEpochMs <= 0L || endEpochMs <= 0L) return false
        return trustedNowMs in startEpochMs until endEpochMs
    }
}

data class CelebrationEvent(
    val id: String,
    val name: String,
    val countryIso: String = "GLOBAL", // "GLOBAL" or ISO-3166-1 alpha-2 e.g. "TZ", "KE", "UG", "US"
    val regionCode: String = "", // optional e.g. "TZ-ZN" (Zanzibar)
    val category: CelebrationCategory,
    val ruleType: HolidayDateRuleType,
    val month: Int = 1, // 1..12
    val day: Int = 1,   // 1..31
    val durationDays: Int = 1,
    val easterOffsetDays: Int = 0, // 0 = Easter Sunday, -2 = Good Friday
    val lunarDateTable: Map<Int, Pair<Int, Int>> = emptyMap(), // year -> (month, day)
    val exactYear: Int = 0,
    val moonSightingOffsetDays: Int = 0, // admin-adjustable ±1 day for Islamic lunar dates
    val priority: Int = 50, // higher wins when holidays collide
    val themeId: CelebrationThemeId = CelebrationThemeId.DEFAULT,
    val seasonalLogoId: CelebrationThemeId = themeId,
    val greetingTitleTemplate: String, // e.g. "Merry Christmas, {name}!"
    val greetingBody: String,
    val appreciationLine: String = "Thank you for being part of NeliPlay. Your Home of Swahili Entertainment.",
    val supportedLanguages: List<String> = listOf("en", "sw"),
    val recommendationCategory: String = "family",
    val freeAccessPromo: CelebrationFreeAccessPromo? = null,
    val isActive: Boolean = true,
    val dataSource: String = "neliplay_verified_calendar_v1",
    val lastVerifiedDate: String = "2026-12-25"
)

data class CountryTimezoneProfile(
    val detectedCountryIso: String = "TZ",
    val confirmedCountryIso: String = "TZ",
    val countryName: String = "Tanzania",
    val regionCode: String = "",
    val ianaTimezone: String = TimeZone.getDefault().id,
    val detectionSource: String = "locale",
    val isManualCountryOverride: Boolean = false,
    val lastSuccessfulDetectionMs: Long = 0L
)

data class CelebrationUserPreferences(
    val holidayThemesEnabled: Boolean = true,
    val festiveAnimationsEnabled: Boolean = true,
    val greetingPopupsEnabled: Boolean = true,
    val largeLockScreenNotificationsEnabled: Boolean = true,
    val movieRecommendationsEnabled: Boolean = true,
    val freeCelebrationAnnouncementsEnabled: Boolean = true,
    val superThanksEnabled: Boolean = true,
    val tvPopupAutoDismissSeconds: Int = 14,
    val previewThemeOverride: CelebrationThemeId? = null
)

data class CelebrationSimulationConfig(
    val enabled: Boolean = false,
    val countryIso: String = "TZ",
    val regionCode: String = "",
    val year: Int = 2026,
    val month: Int = 12,
    val day: Int = 25,
    val ianaTimezone: String = "Africa/Dar_es_Salaam",
    val userName: String = "Baynith",
    val forcedHolidayId: String? = null,
    val platformPreview: String = "mobile" // "mobile" | "tv" | "windows"
)

data class ResolvedCelebrationWindow(
    val event: CelebrationEvent,
    val officialDateIso: String,
    val startLocalEpochMs: Long,
    val endLocalEpochMs: Long,
    val applicableTimezone: String
)

enum class SuperThanksMilestone(
    val key: String,
    val minDaysSinceFirstUse: Int,
    val headline: String,
    val message: String
) {
    FIRST_USE(
        key = "first_use",
        minDaysSinceFirstUse = 0,
        headline = "Welcome to NeliPlay, {name}!",
        message = "We appreciate having you in our community. Enjoy movies, series, Short TV and Live TV anytime."
    ),
    SEVEN_DAYS(
        key = "milestone_7d",
        minDaysSinceFirstUse = 7,
        headline = "7 Days Together, {name}!",
        message = "Thank you for being part of NeliPlay this past week. More amazing Swahili & global stories await you."
    ),
    THIRTY_DAYS(
        key = "milestone_30d",
        minDaysSinceFirstUse = 30,
        headline = "30 Days with NeliPlay, {name}!",
        message = "Thank you for spending a wonderful month with us. Your Home of Swahili Entertainment appreciates you!"
    ),
    HUNDRED_DAYS(
        key = "milestone_100d",
        minDaysSinceFirstUse = 100,
        headline = "100 Days Milestone, {name}!",
        message = "Thank you for being a loyal member of the NeliPlay family. We are proud to entertain you every day."
    ),
    ONE_YEAR(
        key = "milestone_365d",
        minDaysSinceFirstUse = 365,
        headline = "Happy 1-Year Anniversary, {name}!",
        message = "One full year with NeliPlay! Thank you for being part of our journey — here is to many more great moments."
    )
}

data class PendingCelebrationNotification(
    val deliveryKey: String,
    val eventId: String,
    val holidayName: String,
    val themeId: CelebrationThemeId,
    val greetingTitle: String,
    val greetingBody: String,
    val recommendedMediaId: String = "",
    val recommendedMediaTitle: String = "",
    val recommendedPosterUrl: String = "",
    val hasFreeAccess: Boolean = false,
    val expiresAtMs: Long
)

data class CelebrationRuntimeState(
    val profile: CountryTimezoneProfile = CountryTimezoneProfile(),
    val preferences: CelebrationUserPreferences = CelebrationUserPreferences(),
    val simulation: CelebrationSimulationConfig = CelebrationSimulationConfig(),
    val activeWindow: ResolvedCelebrationWindow? = null,
    val secondaryWindows: List<ResolvedCelebrationWindow> = emptyList(),
    val effectiveThemeId: CelebrationThemeId = CelebrationThemeId.DEFAULT,
    val effectiveLogoId: CelebrationThemeId = CelebrationThemeId.DEFAULT,
    val personalizedUserName: String = "Dear NeliPlay User",
    val isFirstTimeVisitor: Boolean = false,
    val isReturningUser: Boolean = false,
    val activePromotion: CelebrationFreeAccessPromo? = null,
    val trustedServerTimeSynced: Boolean = false,
    val trustedServerOffsetMs: Long = 0L,
    val shouldShowWelcomePopup: Boolean = false,
    val pendingSuperThanks: SuperThanksMilestone? = null,
    val allEventsCount: Int = 0,
    val lastEvaluatedAtMs: Long = 0L
) {
    val isCelebrationActive: Boolean
        get() = effectiveThemeId != CelebrationThemeId.DEFAULT
}

/**
 * Verified global calendar computations:
 * - Anonymous Gregorian Easter Computus (exact for any Gregorian year)
 * - US & Canada Thanksgiving calculators
 * - Verified 2025–2028 Islamic & Lunar festival tables with admin moon-sighting offset support
 */
object CelebrationCalendarMath {

    /**
     * Exact Anonymous Gregorian Algorithm for Western Easter Sunday (returns Pair(month 1..12, day 1..31)).
     */
    fun computeGregorianEaster(year: Int): Pair<Int, Int> {
        val a = year % 19
        val b = year / 100
        val c = year % 100
        val d = b / 4
        val e = b % 4
        val f = (b + 8) / 25
        val g = (b - f + 1) / 3
        val h = (19 * a + b - d - g + 15) % 30
        val i = c / 4
        val k = c % 4
        val l = (32 + 2 * e + 2 * i - h - k) % 7
        val m = (a + 11 * h + 22 * l) / 451
        val month = (h + l - 7 * m + 114) / 31
        val day = ((h + l - 7 * m + 114) % 31) + 1
        return month to day
    }

    /**
     * US Thanksgiving: 4th Thursday of November.
     */
    fun computeUsThanksgiving(year: Int): Pair<Int, Int> {
        val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            clear()
            set(year, Calendar.NOVEMBER, 1, 0, 0, 0)
        }
        val firstDow = cal.get(Calendar.DAY_OF_WEEK)
        val deltaToThursday = (Calendar.THURSDAY - firstDow + 7) % 7
        val fourthThursdayDay = 1 + deltaToThursday + 21
        return 11 to fourthThursdayDay
    }

    /**
     * Canada Thanksgiving: 2nd Monday of October.
     */
    fun computeCanadaThanksgiving(year: Int): Pair<Int, Int> {
        val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            clear()
            set(year, Calendar.OCTOBER, 1, 0, 0, 0)
        }
        val firstDow = cal.get(Calendar.DAY_OF_WEEK)
        val deltaToMonday = (Calendar.MONDAY - firstDow + 7) % 7
        val secondMondayDay = 1 + deltaToMonday + 7
        return 10 to secondMondayDay
    }

    fun resolveWindowForYear(
        event: CelebrationEvent,
        year: Int,
        tz: TimeZone
    ): ResolvedCelebrationWindow? {
        if (!event.isActive) return null
        val baseCal = Calendar.getInstance(tz).apply {
            clear()
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }

        when (event.ruleType) {
            HolidayDateRuleType.FIXED_MMDD -> {
                baseCal.set(year, (event.month - 1).coerceIn(0, 11), event.day.coerceIn(1, 31))
            }
            HolidayDateRuleType.EASTER_OFFSET -> {
                val (em, ed) = computeGregorianEaster(year)
                baseCal.set(year, em - 1, ed)
                if (event.easterOffsetDays != 0) {
                    baseCal.add(Calendar.DAY_OF_YEAR, event.easterOffsetDays)
                }
            }
            HolidayDateRuleType.US_THANKSGIVING -> {
                val (tm, td) = computeUsThanksgiving(year)
                baseCal.set(year, tm - 1, td)
            }
            HolidayDateRuleType.CA_THANKSGIVING -> {
                val (tm, td) = computeCanadaThanksgiving(year)
                baseCal.set(year, tm - 1, td)
            }
            HolidayDateRuleType.LUNAR_TABLE_YYYY_MMDD -> {
                val md = event.lunarDateTable[year] ?: return null
                baseCal.set(year, md.first - 1, md.second)
                if (event.moonSightingOffsetDays != 0) {
                    baseCal.add(Calendar.DAY_OF_YEAR, event.moonSightingOffsetDays)
                }
            }
            HolidayDateRuleType.EXACT_YYYY_MMDD -> {
                if (event.exactYear != year) return null
                baseCal.set(year, (event.month - 1).coerceIn(0, 11), event.day.coerceIn(1, 31))
            }
        }

        val startMs = baseCal.timeInMillis
        val officialDateIso = String.format(
            java.util.Locale.US,
            "%04d-%02d-%02d",
            baseCal.get(Calendar.YEAR),
            baseCal.get(Calendar.MONTH) + 1,
            baseCal.get(Calendar.DAY_OF_MONTH)
        )
        val endCal = (baseCal.clone() as Calendar).apply {
            add(Calendar.DAY_OF_YEAR, event.durationDays.coerceAtLeast(1))
        }
        return ResolvedCelebrationWindow(
            event = event,
            officialDateIso = officialDateIso,
            startLocalEpochMs = startMs,
            endLocalEpochMs = endCal.timeInMillis,
            applicableTimezone = tz.id
        )
    }
}

/**
 * Validated built-in global holiday database (extensible via Admin Celebration Studio & remote calendar sync).
 * Dates for Eid, Diwali, and Chinese New Year are verified published 2025–2028 dates (with admin moon-sighting offset).
 */
object NeliGlobalHolidayCatalog {

    val SUPPORTED_COUNTRIES: List<Pair<String, String>> = listOf(
        "TZ" to "Tanzania",
        "KE" to "Kenya",
        "UG" to "Uganda",
        "RW" to "Rwanda",
        "BI" to "Burundi",
        "CD" to "DR Congo",
        "NG" to "Nigeria",
        "ZA" to "South Africa",
        "GH" to "Ghana",
        "US" to "United States",
        "GB" to "United Kingdom",
        "CA" to "Canada",
        "AU" to "Australia",
        "SA" to "Saudi Arabia",
        "AE" to "United Arab Emirates",
        "IN" to "India",
        "CN" to "China",
        "KR" to "South Korea",
        "JP" to "Japan",
        "FR" to "France",
        "DE" to "Germany",
        "BR" to "Brazil",
        "TR" to "Turkey"
    )

    // Verified astronomical/published lunar festival dates (2025–2030)
    private val EID_AL_FITR_DATES = mapOf(
        2025 to (3 to 30),
        2026 to (3 to 20),
        2027 to (3 to 9),
        2028 to (2 to 26),
        2029 to (2 to 14),
        2030 to (2 to 4)
    )

    private val EID_AL_ADHA_DATES = mapOf(
        2025 to (6 to 6),
        2026 to (5 to 27),
        2027 to (5 to 16),
        2028 to (5 to 5),
        2029 to (4 to 24),
        2030 to (4 to 13)
    )

    private val MAULID_NABI_DATES = mapOf(
        2025 to (9 to 4),
        2026 to (8 to 25),
        2027 to (8 to 14),
        2028 to (8 to 3),
        2029 to (7 to 24),
        2030 to (7 to 13)
    )

    private val ISLAMIC_NEW_YEAR_DATES = mapOf(
        2025 to (6 to 26),
        2026 to (6 to 16),
        2027 to (6 to 6),
        2028 to (5 to 25),
        2029 to (5 to 14),
        2030 to (5 to 4)
    )

    private val CHINESE_NEW_YEAR_DATES = mapOf(
        2025 to (1 to 29),
        2026 to (2 to 17),
        2027 to (2 to 6),
        2028 to (1 to 26),
        2029 to (2 to 13),
        2030 to (2 to 3)
    )

    private val DIWALI_DATES = mapOf(
        2025 to (10 to 20),
        2026 to (11 to 8),
        2027 to (10 to 29),
        2028 to (10 to 17),
        2029 to (11 to 5),
        2030 to (10 to 26)
    )

    val builtInEvents: List<CelebrationEvent> = listOf(
        // A. INTERNATIONAL & CHRISTIAN
        CelebrationEvent(
            id = "global_christmas",
            name = "Christmas",
            countryIso = "GLOBAL",
            category = CelebrationCategory.CHRISTIAN,
            ruleType = HolidayDateRuleType.FIXED_MMDD,
            month = 12,
            day = 25,
            durationDays = 1, // Strictly Dec 25 (00:00 -> 23:59), automatically reverts at 00:00 Dec 26
            priority = 95,
            themeId = CelebrationThemeId.CHRISTMAS,
            greetingTitleTemplate = "Merry Christmas, {name}!",
            greetingBody = "May your Christmas be filled with joy, peace, warmth and endless entertainment.",
            recommendationCategory = "christmas"
        ),
        CelebrationEvent(
            id = "global_new_year",
            name = "New Year",
            countryIso = "GLOBAL",
            category = CelebrationCategory.INTERNATIONAL,
            ruleType = HolidayDateRuleType.FIXED_MMDD,
            month = 1,
            day = 1,
            durationDays = 1, // Strictly Jan 1 (00:00 -> 23:59), automatically reverts at 00:00 Jan 2
            priority = 92,
            themeId = CelebrationThemeId.NEW_YEAR,
            greetingTitleTemplate = "Happy New Year, {name}!",
            greetingBody = "Thank you for being part of our journey. We wish you new dreams and an amazing year ahead.",
            recommendationCategory = "new_year"
        ),
        CelebrationEvent(
            id = "global_valentine",
            name = "Valentine's Day",
            countryIso = "GLOBAL",
            category = CelebrationCategory.INTERNATIONAL,
            ruleType = HolidayDateRuleType.FIXED_MMDD,
            month = 2,
            day = 14,
            durationDays = 1,
            priority = 70,
            themeId = CelebrationThemeId.VALENTINE,
            greetingTitleTemplate = "Happy Valentine's Day, {name}!",
            greetingBody = "May love, warmth and happiness fill your heart today and always.",
            recommendationCategory = "romance"
        ),
        CelebrationEvent(
            id = "global_womens_day",
            name = "International Women's Day",
            countryIso = "GLOBAL",
            category = CelebrationCategory.INTERNATIONAL,
            ruleType = HolidayDateRuleType.FIXED_MMDD,
            month = 3,
            day = 8,
            durationDays = 1,
            priority = 65,
            themeId = CelebrationThemeId.VALENTINE,
            seasonalLogoId = CelebrationThemeId.DEFAULT,
            greetingTitleTemplate = "Happy Women's Day, {name}!",
            greetingBody = "Celebrating inspiring women, bold stories and unforgettable cinema around the world.",
            recommendationCategory = "drama"
        ),
        CelebrationEvent(
            id = "global_africa_day",
            name = "Africa Day",
            countryIso = "GLOBAL",
            category = CelebrationCategory.INTERNATIONAL,
            ruleType = HolidayDateRuleType.FIXED_MMDD,
            month = 5,
            day = 25,
            durationDays = 1,
            priority = 76,
            themeId = CelebrationThemeId.AFRICA_DAY,
            greetingTitleTemplate = "Happy Africa Day, {name}!",
            greetingBody = "One continent, one family. Celebrating African stories, culture and Swahili cinema.",
            recommendationCategory = "african"
        ),
        CelebrationEvent(
            id = "global_childrens_day",
            name = "International Children's Day",
            countryIso = "GLOBAL",
            category = CelebrationCategory.INTERNATIONAL,
            ruleType = HolidayDateRuleType.FIXED_MMDD,
            month = 6,
            day = 1,
            durationDays = 1,
            priority = 60,
            themeId = CelebrationThemeId.EASTER,
            seasonalLogoId = CelebrationThemeId.DEFAULT,
            greetingTitleTemplate = "Happy Children's Day, {name}!",
            greetingBody = "Enjoy heartwarming family adventures and joyful animated favorites together on NeliPlay.",
            recommendationCategory = "family"
        ),
        CelebrationEvent(
            id = "global_good_friday",
            name = "Good Friday",
            countryIso = "GLOBAL",
            category = CelebrationCategory.CHRISTIAN,
            ruleType = HolidayDateRuleType.EASTER_OFFSET,
            easterOffsetDays = -2,
            durationDays = 1,
            priority = 78,
            themeId = CelebrationThemeId.EASTER,
            greetingTitleTemplate = "Peaceful Good Friday, {name}!",
            greetingBody = "Wishing you quiet reflection, grace and comfort with your loved ones.",
            recommendationCategory = "easter"
        ),
        CelebrationEvent(
            id = "global_easter",
            name = "Easter",
            countryIso = "GLOBAL",
            category = CelebrationCategory.CHRISTIAN,
            ruleType = HolidayDateRuleType.EASTER_OFFSET,
            easterOffsetDays = 0,
            durationDays = 2, // Easter Sunday & Easter Monday
            priority = 88,
            themeId = CelebrationThemeId.EASTER,
            greetingTitleTemplate = "Happy Easter, {name}!",
            greetingBody = "May this Easter bring new hope, joy and blessings to you and your family.",
            recommendationCategory = "easter"
        ),

        // C. ISLAMIC
        CelebrationEvent(
            id = "global_eid_al_fitr",
            name = "Eid al-Fitr",
            countryIso = "GLOBAL",
            category = CelebrationCategory.ISLAMIC,
            ruleType = HolidayDateRuleType.LUNAR_TABLE_YYYY_MMDD,
            lunarDateTable = EID_AL_FITR_DATES,
            durationDays = 3,
            priority = 94,
            themeId = CelebrationThemeId.EID,
            greetingTitleTemplate = "Eid Mubarak, {name}!",
            greetingBody = "May this blessed Eid al-Fitr bring peace, happiness and prosperity to you and your family.",
            recommendationCategory = "eid"
        ),
        CelebrationEvent(
            id = "global_eid_al_adha",
            name = "Eid al-Adha",
            countryIso = "GLOBAL",
            category = CelebrationCategory.ISLAMIC,
            ruleType = HolidayDateRuleType.LUNAR_TABLE_YYYY_MMDD,
            lunarDateTable = EID_AL_ADHA_DATES,
            durationDays = 3,
            priority = 93,
            themeId = CelebrationThemeId.EID,
            greetingTitleTemplate = "Eid al-Adha Mubarak, {name}!",
            greetingBody = "Wishing you faith, gratitude, joy and peaceful moments with family and friends.",
            recommendationCategory = "eid"
        ),
        CelebrationEvent(
            id = "global_maulid_nabi",
            name = "Maulid Nabi",
            countryIso = "GLOBAL",
            category = CelebrationCategory.ISLAMIC,
            ruleType = HolidayDateRuleType.LUNAR_TABLE_YYYY_MMDD,
            lunarDateTable = MAULID_NABI_DATES,
            durationDays = 1,
            priority = 92,
            themeId = CelebrationThemeId.MAULID,
            greetingTitleTemplate = "Happy Maulid Mubarak, {name}!",
            greetingBody = "May the blessings of Prophet Muhammad (PBUH) bring peace, guidance and happiness to all.",
            recommendationCategory = "eid"
        ),
        CelebrationEvent(
            id = "global_islamic_new_year",
            name = "Islamic New Year",
            countryIso = "GLOBAL",
            category = CelebrationCategory.ISLAMIC,
            ruleType = HolidayDateRuleType.LUNAR_TABLE_YYYY_MMDD,
            lunarDateTable = ISLAMIC_NEW_YEAR_DATES,
            durationDays = 1,
            priority = 74,
            themeId = CelebrationThemeId.EID,
            seasonalLogoId = CelebrationThemeId.DEFAULT,
            greetingTitleTemplate = "Happy Islamic New Year, {name}!",
            greetingBody = "May the new Hijri year bring peace, health and blessings to your home.",
            recommendationCategory = "eid"
        ),

        // D. NATIONAL & REGIONAL
        CelebrationEvent(
            id = "tz_independence_day",
            name = "Tanzania Independence Day",
            countryIso = "TZ",
            category = CelebrationCategory.NATIONAL,
            ruleType = HolidayDateRuleType.FIXED_MMDD,
            month = 12,
            day = 9,
            durationDays = 1,
            priority = 96,
            themeId = CelebrationThemeId.TANZANIA_INDEPENDENCE,
            greetingTitleTemplate = "Happy Independence Day Tanzania, {name}!",
            greetingBody = "Together for a stronger, more united Tanzania. Celebrate with Swahili & Tanzanian entertainment.",
            recommendationCategory = "tanzania"
        ),
        CelebrationEvent(
            id = "tz_union_day",
            name = "Tanzania Union Day",
            countryIso = "TZ",
            category = CelebrationCategory.NATIONAL,
            ruleType = HolidayDateRuleType.FIXED_MMDD,
            month = 4,
            day = 26,
            durationDays = 1,
            priority = 90,
            themeId = CelebrationThemeId.TANZANIA_INDEPENDENCE,
            seasonalLogoId = CelebrationThemeId.DEFAULT,
            greetingTitleTemplate = "Happy Union Day Tanzania, {name}!",
            greetingBody = "Celebrating unity, peace and Swahili culture across Tanzania.",
            recommendationCategory = "tanzania"
        ),
        CelebrationEvent(
            id = "tz_zanzibar_revolution_day",
            name = "Zanzibar Revolution Day",
            countryIso = "TZ",
            regionCode = "TZ-ZN",
            category = CelebrationCategory.REGIONAL,
            ruleType = HolidayDateRuleType.FIXED_MMDD,
            month = 1,
            day = 12,
            durationDays = 1,
            priority = 84,
            themeId = CelebrationThemeId.TANZANIA_INDEPENDENCE,
            seasonalLogoId = CelebrationThemeId.DEFAULT,
            greetingTitleTemplate = "Happy Zanzibar Revolution Day, {name}!",
            greetingBody = "Warm wishes across Zanzibar and Tanzania with Swahili favorites on NeliPlay.",
            recommendationCategory = "tanzania"
        ),
        CelebrationEvent(
            id = "ke_madaraka_day",
            name = "Kenya Madaraka Day",
            countryIso = "KE",
            category = CelebrationCategory.NATIONAL,
            ruleType = HolidayDateRuleType.FIXED_MMDD,
            month = 6,
            day = 1,
            durationDays = 1,
            priority = 91,
            themeId = CelebrationThemeId.KENYA_NATIONAL,
            greetingTitleTemplate = "Happy Madaraka Day Kenya, {name}!",
            greetingBody = "Celebrating Kenya's pride, heritage and East African entertainment on NeliPlay.",
            recommendationCategory = "african"
        ),
        CelebrationEvent(
            id = "ke_mashujaa_day",
            name = "Kenya Mashujaa Day",
            countryIso = "KE",
            category = CelebrationCategory.NATIONAL,
            ruleType = HolidayDateRuleType.FIXED_MMDD,
            month = 10,
            day = 20,
            durationDays = 1,
            priority = 90,
            themeId = CelebrationThemeId.KENYA_NATIONAL,
            greetingTitleTemplate = "Happy Mashujaa Day, {name}!",
            greetingBody = "Honoring Kenya's heroes with top East African stories and blockbusters.",
            recommendationCategory = "african"
        ),
        CelebrationEvent(
            id = "ke_jamhuri_day",
            name = "Kenya Jamhuri Day",
            countryIso = "KE",
            category = CelebrationCategory.NATIONAL,
            ruleType = HolidayDateRuleType.FIXED_MMDD,
            month = 12,
            day = 12,
            durationDays = 1,
            priority = 92,
            themeId = CelebrationThemeId.KENYA_NATIONAL,
            greetingTitleTemplate = "Happy Jamhuri Day Kenya, {name}!",
            greetingBody = "Celebrating freedom, unity and Kenyan culture on NeliPlay.",
            recommendationCategory = "african"
        ),
        CelebrationEvent(
            id = "ug_independence_day",
            name = "Uganda Independence Day",
            countryIso = "UG",
            category = CelebrationCategory.NATIONAL,
            ruleType = HolidayDateRuleType.FIXED_MMDD,
            month = 10,
            day = 9,
            durationDays = 1,
            priority = 92,
            themeId = CelebrationThemeId.UGANDA_INDEPENDENCE,
            greetingTitleTemplate = "Happy Independence Day Uganda, {name}!",
            greetingBody = "Celebrating the Pearl of Africa with great cinema and family entertainment.",
            recommendationCategory = "african"
        ),
        CelebrationEvent(
            id = "us_independence_day",
            name = "United States Independence Day",
            countryIso = "US",
            category = CelebrationCategory.NATIONAL,
            ruleType = HolidayDateRuleType.FIXED_MMDD,
            month = 7,
            day = 4,
            durationDays = 1,
            priority = 91,
            themeId = CelebrationThemeId.NATIONAL_DAY,
            greetingTitleTemplate = "Happy Fourth of July, {name}!",
            greetingBody = "Enjoy summer blockbusters, action classics and celebration picks on NeliPlay.",
            recommendationCategory = "action"
        ),
        CelebrationEvent(
            id = "ng_independence_day",
            name = "Nigeria Independence Day",
            countryIso = "NG",
            category = CelebrationCategory.NATIONAL,
            ruleType = HolidayDateRuleType.FIXED_MMDD,
            month = 10,
            day = 1,
            durationDays = 1,
            priority = 91,
            themeId = CelebrationThemeId.AFRICA_DAY,
            greetingTitleTemplate = "Happy Independence Day Nigeria, {name}!",
            greetingBody = "Celebrating Nigerian creativity, unity and cinema on NeliPlay.",
            recommendationCategory = "african"
        ),
        CelebrationEvent(
            id = "za_freedom_day",
            name = "South Africa Freedom Day",
            countryIso = "ZA",
            category = CelebrationCategory.NATIONAL,
            ruleType = HolidayDateRuleType.FIXED_MMDD,
            month = 4,
            day = 27,
            durationDays = 1,
            priority = 90,
            themeId = CelebrationThemeId.NATIONAL_DAY,
            greetingTitleTemplate = "Happy Freedom Day, {name}!",
            greetingBody = "Celebrating South Africa with inspiring African and global cinema.",
            recommendationCategory = "african"
        ),
        CelebrationEvent(
            id = "in_independence_day",
            name = "India Independence Day",
            countryIso = "IN",
            category = CelebrationCategory.NATIONAL,
            ruleType = HolidayDateRuleType.FIXED_MMDD,
            month = 8,
            day = 15,
            durationDays = 1,
            priority = 91,
            themeId = CelebrationThemeId.NATIONAL_DAY,
            greetingTitleTemplate = "Happy Independence Day India, {name}!",
            greetingBody = "Wishing you pride, peace and great entertainment on NeliPlay.",
            recommendationCategory = "drama"
        ),
        CelebrationEvent(
            id = "sa_national_day",
            name = "Saudi National Day",
            countryIso = "SA",
            category = CelebrationCategory.NATIONAL,
            ruleType = HolidayDateRuleType.FIXED_MMDD,
            month = 9,
            day = 23,
            durationDays = 1,
            priority = 91,
            themeId = CelebrationThemeId.EID,
            seasonalLogoId = CelebrationThemeId.DEFAULT,
            greetingTitleTemplate = "Happy Saudi National Day, {name}!",
            greetingBody = "Warmest wishes on Saudi National Day from the NeliPlay family.",
            recommendationCategory = "family"
        ),
        CelebrationEvent(
            id = "gb_bank_holiday_may",
            name = "UK Spring Celebration",
            countryIso = "GB",
            category = CelebrationCategory.NATIONAL,
            ruleType = HolidayDateRuleType.FIXED_MMDD,
            month = 5,
            day = 1,
            durationDays = 1,
            priority = 82,
            themeId = CelebrationThemeId.NATIONAL_DAY,
            greetingTitleTemplate = "Happy May Holiday, {name}!",
            greetingBody = "Relax and enjoy top movies and series this holiday on NeliPlay.",
            recommendationCategory = "family"
        ),
        CelebrationEvent(
            id = "cn_national_day",
            name = "China National Day",
            countryIso = "CN",
            category = CelebrationCategory.NATIONAL,
            ruleType = HolidayDateRuleType.FIXED_MMDD,
            month = 10,
            day = 1,
            durationDays = 3,
            priority = 90,
            themeId = CelebrationThemeId.CHINESE_NEW_YEAR,
            greetingTitleTemplate = "Happy National Day, {name}!",
            greetingBody = "Wishing you a joyful Golden Week with cinema and series on NeliPlay.",
            recommendationCategory = "action"
        ),

        // E. CULTURAL
        CelebrationEvent(
            id = "cultural_diwali",
            name = "Diwali",
            countryIso = "GLOBAL",
            category = CelebrationCategory.CULTURAL,
            ruleType = HolidayDateRuleType.LUNAR_TABLE_YYYY_MMDD,
            lunarDateTable = DIWALI_DATES,
            durationDays = 2,
            priority = 86,
            themeId = CelebrationThemeId.DIWALI,
            greetingTitleTemplate = "Happy Diwali, {name}!",
            greetingBody = "May the Festival of Lights brighten your home with joy, prosperity and great cinema.",
            recommendationCategory = "diwali"
        ),
        CelebrationEvent(
            id = "cultural_chinese_new_year",
            name = "Chinese New Year",
            countryIso = "CN",
            category = CelebrationCategory.CULTURAL,
            ruleType = HolidayDateRuleType.LUNAR_TABLE_YYYY_MMDD,
            lunarDateTable = CHINESE_NEW_YEAR_DATES,
            durationDays = 3,
            priority = 94,
            themeId = CelebrationThemeId.CHINESE_NEW_YEAR,
            greetingTitleTemplate = "Happy Lunar New Year, {name}!",
            greetingBody = "Wishing you good fortune, happiness and prosperity in the New Year!",
            recommendationCategory = "lunar_new_year"
        ),
        CelebrationEvent(
            id = "cultural_us_thanksgiving",
            name = "Thanksgiving",
            countryIso = "US",
            category = CelebrationCategory.CULTURAL,
            ruleType = HolidayDateRuleType.US_THANKSGIVING,
            durationDays = 2,
            priority = 90,
            themeId = CelebrationThemeId.THANKSGIVING,
            greetingTitleTemplate = "Happy Thanksgiving, {name}!",
            greetingBody = "Gratitude always. Enjoy cozy family favorites together on NeliPlay.",
            recommendationCategory = "family"
        ),
        CelebrationEvent(
            id = "cultural_ca_thanksgiving",
            name = "Thanksgiving (Canada)",
            countryIso = "CA",
            category = CelebrationCategory.CULTURAL,
            ruleType = HolidayDateRuleType.CA_THANKSGIVING,
            durationDays = 1,
            priority = 90,
            themeId = CelebrationThemeId.THANKSGIVING,
            greetingTitleTemplate = "Happy Thanksgiving, {name}!",
            greetingBody = "Wishing you warmth, gratitude and joyful moments with loved ones.",
            recommendationCategory = "family"
        )
    )
}
