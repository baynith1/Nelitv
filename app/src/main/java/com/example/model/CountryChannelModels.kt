package com.example.model

/**
 * Canonical Live TV category taxonomy enforced across all countries in the world.
 * Every country view guarantees News, Sports, Movies, Kids, Music, and more.
 */
enum class WorldChannelCategory(
    val key: String,
    val displayLabel: String
) {
    NEWS("news", "News"),
    SPORTS("sports", "Sports"),
    MOVIES("movies", "Movies"),
    KIDS("kids", "Kids"),
    MUSIC("music", "Music"),
    ENTERTAINMENT("entertainment", "Entertainment"),
    DOCUMENTARY("documentary", "Documentary"),
    GENERAL("general", "General");

    companion object {
        fun fromRawTag(raw: String, title: String = ""): WorldChannelCategory {
            val combined = "${raw.trim()} ${title.trim()}".lowercase()
            return when {
                combined.contains("kid") ||
                    combined.contains("cartoon") ||
                    combined.contains("anim") ||
                    combined.contains("toon") ||
                    combined.contains("junior") ||
                    combined.contains("nick jr") ||
                    combined.contains("baby") ||
                    combined.contains("lego") ||
                    combined.contains("mr bean") ||
                    combined.contains("mr. bean") ||
                    combined.contains("tom and jerry") ||
                    combined.contains("tinypop") ||
                    combined.contains("pop kids") ||
                    combined.contains("moonbug") -> KIDS

                combined.contains("sport") ||
                    combined.contains("football") ||
                    combined.contains("soccer") ||
                    combined.contains("espn") ||
                    combined.contains("bein") ||
                    combined.contains("fifa") ||
                    combined.contains("mutv") ||
                    combined.contains("real madrid") ||
                    combined.contains("inter tv") ||
                    combined.contains("red bull") ||
                    combined.contains("tnt sport") ||
                    combined.contains("wwe") ||
                    combined.contains("racing") -> SPORTS

                combined.contains("movie") ||
                    combined.contains("cinema") ||
                    combined.contains("film") ||
                    combined.contains("sinema") ||
                    combined.contains("mbc 2") ||
                    combined.contains("kix") ||
                    combined.contains("comedy") -> MOVIES

                combined.contains("music") ||
                    combined.contains("mtv") ||
                    combined.contains("trace") ||
                    combined.contains("vevo") ||
                    combined.contains("hits") ||
                    combined.contains("wasafi") ||
                    combined.contains("crown") ||
                    combined.contains("radio") -> MUSIC

                combined.contains("news") ||
                    combined.contains("bbc") ||
                    combined.contains("cnn") ||
                    combined.contains("jazeera") ||
                    combined.contains("france 24") ||
                    combined.contains("dw ") ||
                    combined.contains("euronews") ||
                    combined.contains("nhk") ||
                    combined.contains("cgtn") ||
                    combined.contains("sky news") ||
                    combined.contains("abc news") ||
                    combined.contains("cbs news") ||
                    combined.contains("tbc") ||
                    combined.contains("citizen") -> NEWS

                combined.contains("doc") ||
                    combined.contains("safari") ||
                    combined.contains("wild") ||
                    combined.contains("nature") ||
                    combined.contains("science") ||
                    combined.contains("history") ||
                    combined.contains("travel") -> DOCUMENTARY

                combined.contains("entertain") ||
                    combined.contains("drama") ||
                    combined.contains("series") ||
                    combined.contains("lifestyle") -> ENTERTAINMENT

                else -> GENERAL
            }
        }
    }
}

/**
 * Strongly-typed Live TV channel database entry organized by country, category,
 * primary stream URL, 3 backup stream URLs, logo URL, and title.
 */
data class StructuredCountryChannel(
    val id: String,
    val title: String,
    val countryCode: String,
    val countryName: String,
    val category: WorldChannelCategory,
    val streamUrl: String,
    val backupUrl1: String,
    val backupUrl2: String,
    val backupUrl3: String,
    val logoUrl: String,
    val language: String = "en",
    val description: String = "",
    val isUniversalAllNations: Boolean = false
) {
    fun toLiveChannel(): LiveChannel {
        val cleanPrimary = streamUrl.trim()
        val distinctBackups = listOf(backupUrl1, backupUrl2, backupUrl3)
            .map { it.trim() }
            .filter { it.startsWith("http", ignoreCase = true) && it != cleanPrimary }
            .distinct()
        val resolvedFormat = when {
            cleanPrimary.contains(".mpd", ignoreCase = true) -> "dash"
            cleanPrimary.contains(".mp4", ignoreCase = true) -> "mp4"
            else -> "hls"
        }
        val categoryTags = buildList {
            add(category.key)
            if (countryName.isNotBlank() && !countryCode.equals("ALL", ignoreCase = true)) {
                add(countryName.lowercase())
            }
            if (isUniversalAllNations) {
                add("universal")
            }
        }.distinct()

        return LiveChannel(
            id = id,
            name = title,
            description = description.ifBlank { "$countryName • ${category.displayLabel} Live HD" },
            streamUrl = cleanPrimary,
            streamFormat = resolvedFormat,
            thumbnailUrl = logoUrl.ifBlank { DEFAULT_WORLD_CHANNEL_POSTER },
            categories = categoryTags,
            language = language.ifBlank { "en" },
            isLiveBroadcast = true,
            country = countryName,
            featured = isUniversalAllNations,
            backupStreamUrl = distinctBackups.firstOrNull().orEmpty(),
            backupStreamUrls = distinctBackups,
            countryCode = countryCode.uppercase(),
            isUniversalAllNations = isUniversalAllNations
        )
    }

    companion object {
        const val DEFAULT_WORLD_CHANNEL_POSTER =
            "android.resource://com.nelitv.app/drawable/channel_poster_world_live"
    }
}

/**
 * Country directory entry representing every nation in the world with ISO-2 code,
 * IPTV-Org playlist slug, display name, flag emoji, and geographic region.
 */
data class WorldCountryEntry(
    val code: String,
    val name: String,
    val flag: String,
    val region: String,
    val iptvOrgSlug: String = code.lowercase(),
    val isFeaturedQuickPick: Boolean = false
) {
    /**
     * Compact label shown on the Live TV header Globe pill (e.g. "All", "USA", "UK", "TZ", "KE", "UAE").
     */
    val shortDisplayCode: String
        get() = when (code.uppercase()) {
            "ALL" -> "All"
            "US" -> "USA"
            "GB" -> "UK"
            "AE" -> "UAE"
            "ZA" -> "RSA"
            else -> code.uppercase()
        }
}

/**
 * Complete global ISO-3166 world country registry grouped by region and A-Z alphabetical order.
 */
object WorldCountriesDirectory {

    val ALL_NATIONS = WorldCountryEntry(
        code = "ALL",
        name = "All Nations",
        flag = "🌍",
        region = "Global",
        iptvOrgSlug = "",
        isFeaturedQuickPick = true
    )

    val allCountries: List<WorldCountryEntry> = listOf(
        // East Africa
        WorldCountryEntry("TZ", "Tanzania", "🇹🇿", "East Africa", isFeaturedQuickPick = true),
        WorldCountryEntry("KE", "Kenya", "🇰🇪", "East Africa", isFeaturedQuickPick = true),
        WorldCountryEntry("UG", "Uganda", "🇺🇬", "East Africa", isFeaturedQuickPick = true),
        WorldCountryEntry("RW", "Rwanda", "🇷🇼", "East Africa"),
        WorldCountryEntry("BI", "Burundi", "🇧🇮", "East Africa"),
        WorldCountryEntry("ET", "Ethiopia", "🇪🇹", "East Africa"),
        WorldCountryEntry("SO", "Somalia", "🇸🇴", "East Africa"),
        WorldCountryEntry("SS", "South Sudan", "🇸🇸", "East Africa"),
        WorldCountryEntry("DJ", "Djibouti", "🇩🇯", "East Africa"),
        WorldCountryEntry("ER", "Eritrea", "🇪🇷", "East Africa"),
        WorldCountryEntry("KM", "Comoros", "🇰🇲", "East Africa"),
        WorldCountryEntry("SC", "Seychelles", "🇸🇨", "East Africa"),
        WorldCountryEntry("MU", "Mauritius", "🇲🇺", "East Africa"),
        WorldCountryEntry("MG", "Madagascar", "🇲🇬", "East Africa"),

        // Rest of Africa
        WorldCountryEntry("ZA", "South Africa", "🇿🇦", "Africa", isFeaturedQuickPick = true),
        WorldCountryEntry("NG", "Nigeria", "🇳🇬", "Africa", isFeaturedQuickPick = true),
        WorldCountryEntry("GH", "Ghana", "🇬🇭", "Africa", isFeaturedQuickPick = true),
        WorldCountryEntry("EG", "Egypt", "🇪🇬", "Africa", isFeaturedQuickPick = true),
        WorldCountryEntry("CD", "DR Congo", "🇨🇩", "Africa"),
        WorldCountryEntry("CG", "Republic of the Congo", "🇨🇬", "Africa"),
        WorldCountryEntry("CM", "Cameroon", "🇨🇲", "Africa"),
        WorldCountryEntry("CI", "Ivory Coast", "🇨🇮", "Africa"),
        WorldCountryEntry("SN", "Senegal", "🇸🇳", "Africa"),
        WorldCountryEntry("MA", "Morocco", "🇲🇦", "Africa"),
        WorldCountryEntry("DZ", "Algeria", "🇩🇿", "Africa"),
        WorldCountryEntry("TN", "Tunisia", "🇹🇳", "Africa"),
        WorldCountryEntry("LY", "Libya", "🇱🇾", "Africa"),
        WorldCountryEntry("SD", "Sudan", "🇸🇩", "Africa"),
        WorldCountryEntry("AO", "Angola", "🇦🇴", "Africa"),
        WorldCountryEntry("MZ", "Mozambique", "🇲🇿", "Africa"),
        WorldCountryEntry("ZM", "Zambia", "🇿🇲", "Africa"),
        WorldCountryEntry("ZW", "Zimbabwe", "🇿🇼", "Africa"),
        WorldCountryEntry("MW", "Malawi", "🇲🇼", "Africa"),
        WorldCountryEntry("BW", "Botswana", "🇧🇼", "Africa"),
        WorldCountryEntry("NA", "Namibia", "🇳🇦", "Africa"),
        WorldCountryEntry("LS", "Lesotho", "🇱🇸", "Africa"),
        WorldCountryEntry("SZ", "Eswatini", "🇸🇿", "Africa"),
        WorldCountryEntry("BJ", "Benin", "🇧🇯", "Africa"),
        WorldCountryEntry("BF", "Burkina Faso", "🇧🇫", "Africa"),
        WorldCountryEntry("CV", "Cape Verde", "🇨🇻", "Africa"),
        WorldCountryEntry("CF", "Central African Republic", "🇨🇫", "Africa"),
        WorldCountryEntry("TD", "Chad", "🇹🇩", "Africa"),
        WorldCountryEntry("GQ", "Equatorial Guinea", "🇬🇶", "Africa"),
        WorldCountryEntry("GA", "Gabon", "🇬🇦", "Africa"),
        WorldCountryEntry("GM", "Gambia", "🇬🇲", "Africa"),
        WorldCountryEntry("GN", "Guinea", "🇬🇳", "Africa"),
        WorldCountryEntry("GW", "Guinea-Bissau", "🇬🇼", "Africa"),
        WorldCountryEntry("LR", "Liberia", "🇱🇷", "Africa"),
        WorldCountryEntry("ML", "Mali", "🇲🇱", "Africa"),
        WorldCountryEntry("MR", "Mauritania", "🇲🇷", "Africa"),
        WorldCountryEntry("NE", "Niger", "🇳🇪", "Africa"),
        WorldCountryEntry("ST", "Sao Tome & Principe", "🇸🇹", "Africa"),
        WorldCountryEntry("SL", "Sierra Leone", "🇸🇱", "Africa"),
        WorldCountryEntry("TG", "Togo", "🇹🇬", "Africa"),

        // Europe
        WorldCountryEntry("GB", "United Kingdom", "🇬🇧", "Europe", iptvOrgSlug = "uk", isFeaturedQuickPick = true),
        WorldCountryEntry("FR", "France", "🇫🇷", "Europe", isFeaturedQuickPick = true),
        WorldCountryEntry("DE", "Germany", "🇩🇪", "Europe", isFeaturedQuickPick = true),
        WorldCountryEntry("ES", "Spain", "🇪🇸", "Europe", isFeaturedQuickPick = true),
        WorldCountryEntry("IT", "Italy", "🇮🇹", "Europe", isFeaturedQuickPick = true),
        WorldCountryEntry("PT", "Portugal", "🇵🇹", "Europe"),
        WorldCountryEntry("NL", "Netherlands", "🇳🇱", "Europe"),
        WorldCountryEntry("BE", "Belgium", "🇧🇪", "Europe"),
        WorldCountryEntry("CH", "Switzerland", "🇨🇭", "Europe"),
        WorldCountryEntry("AT", "Austria", "🇦🇹", "Europe"),
        WorldCountryEntry("SE", "Sweden", "🇸🇪", "Europe"),
        WorldCountryEntry("NO", "Norway", "🇳🇴", "Europe"),
        WorldCountryEntry("DK", "Denmark", "🇩🇰", "Europe"),
        WorldCountryEntry("FI", "Finland", "🇫🇮", "Europe"),
        WorldCountryEntry("IS", "Iceland", "🇮🇸", "Europe"),
        WorldCountryEntry("IE", "Ireland", "🇮🇪", "Europe"),
        WorldCountryEntry("PL", "Poland", "🇵🇱", "Europe"),
        WorldCountryEntry("CZ", "Czechia", "🇨🇿", "Europe"),
        WorldCountryEntry("SK", "Slovakia", "🇸🇰", "Europe"),
        WorldCountryEntry("HU", "Hungary", "🇭🇺", "Europe"),
        WorldCountryEntry("RO", "Romania", "🇷🇴", "Europe"),
        WorldCountryEntry("BG", "Bulgaria", "🇧🇬", "Europe"),
        WorldCountryEntry("GR", "Greece", "🇬🇷", "Europe"),
        WorldCountryEntry("HR", "Croatia", "🇭🇷", "Europe"),
        WorldCountryEntry("RS", "Serbia", "🇷🇸", "Europe"),
        WorldCountryEntry("BA", "Bosnia & Herzegovina", "🇧🇦", "Europe"),
        WorldCountryEntry("SI", "Slovenia", "🇸🇮", "Europe"),
        WorldCountryEntry("ME", "Montenegro", "🇲🇪", "Europe"),
        WorldCountryEntry("MK", "North Macedonia", "🇲🇰", "Europe"),
        WorldCountryEntry("AL", "Albania", "🇦🇱", "Europe"),
        WorldCountryEntry("UA", "Ukraine", "🇺🇦", "Europe"),
        WorldCountryEntry("BY", "Belarus", "🇧🇾", "Europe"),
        WorldCountryEntry("RU", "Russia", "🇷🇺", "Europe"),
        WorldCountryEntry("MD", "Moldova", "🇲🇩", "Europe"),
        WorldCountryEntry("LT", "Lithuania", "🇱🇹", "Europe"),
        WorldCountryEntry("LV", "Latvia", "🇱🇻", "Europe"),
        WorldCountryEntry("EE", "Estonia", "🇪🇪", "Europe"),
        WorldCountryEntry("LU", "Luxembourg", "🇱🇺", "Europe"),
        WorldCountryEntry("MT", "Malta", "🇲🇹", "Europe"),
        WorldCountryEntry("CY", "Cyprus", "🇨🇾", "Europe"),
        WorldCountryEntry("AD", "Andorra", "🇦🇩", "Europe"),
        WorldCountryEntry("MC", "Monaco", "🇲🇨", "Europe"),
        WorldCountryEntry("SM", "San Marino", "🇸🇲", "Europe"),
        WorldCountryEntry("LI", "Liechtenstein", "🇱🇮", "Europe"),
        WorldCountryEntry("VA", "Vatican City", "🇻🇦", "Europe"),

        // Americas
        WorldCountryEntry("US", "United States", "🇺🇸", "Americas", isFeaturedQuickPick = true),
        WorldCountryEntry("CA", "Canada", "🇨🇦", "Americas", isFeaturedQuickPick = true),
        WorldCountryEntry("BR", "Brazil", "🇧🇷", "Americas", isFeaturedQuickPick = true),
        WorldCountryEntry("MX", "Mexico", "🇲🇽", "Americas", isFeaturedQuickPick = true),
        WorldCountryEntry("AR", "Argentina", "🇦🇷", "Americas"),
        WorldCountryEntry("CO", "Colombia", "🇨🇴", "Americas"),
        WorldCountryEntry("CL", "Chile", "🇨🇱", "Americas"),
        WorldCountryEntry("PE", "Peru", "🇵🇪", "Americas"),
        WorldCountryEntry("VE", "Venezuela", "🇻🇪", "Americas"),
        WorldCountryEntry("EC", "Ecuador", "🇪🇨", "Americas"),
        WorldCountryEntry("BO", "Bolivia", "🇧🇴", "Americas"),
        WorldCountryEntry("PY", "Paraguay", "🇵🇾", "Americas"),
        WorldCountryEntry("UY", "Uruguay", "🇺🇾", "Americas"),
        WorldCountryEntry("GY", "Guyana", "🇬🇾", "Americas"),
        WorldCountryEntry("SR", "Suriname", "🇸🇷", "Americas"),
        WorldCountryEntry("CR", "Costa Rica", "🇨🇷", "Americas"),
        WorldCountryEntry("PA", "Panama", "🇵🇦", "Americas"),
        WorldCountryEntry("GT", "Guatemala", "🇬🇹", "Americas"),
        WorldCountryEntry("HN", "Honduras", "🇭🇳", "Americas"),
        WorldCountryEntry("SV", "El Salvador", "🇸🇻", "Americas"),
        WorldCountryEntry("NI", "Nicaragua", "🇳🇮", "Americas"),
        WorldCountryEntry("BZ", "Belize", "🇧🇿", "Americas"),
        WorldCountryEntry("CU", "Cuba", "🇨🇺", "Americas"),
        WorldCountryEntry("DO", "Dominican Republic", "🇩🇴", "Americas"),
        WorldCountryEntry("JM", "Jamaica", "🇯🇲", "Americas"),
        WorldCountryEntry("HT", "Haiti", "🇭🇹", "Americas"),
        WorldCountryEntry("TT", "Trinidad & Tobago", "🇹🇹", "Americas"),
        WorldCountryEntry("BS", "Bahamas", "🇧🇸", "Americas"),
        WorldCountryEntry("BB", "Barbados", "🇧🇧", "Americas"),
        WorldCountryEntry("LC", "Saint Lucia", "🇱🇨", "Americas"),
        WorldCountryEntry("GD", "Grenada", "🇬🇩", "Americas"),
        WorldCountryEntry("AG", "Antigua & Barbuda", "🇦🇬", "Americas"),
        WorldCountryEntry("DM", "Dominica", "🇩🇲", "Americas"),
        WorldCountryEntry("KN", "Saint Kitts & Nevis", "🇰🇳", "Americas"),
        WorldCountryEntry("VC", "Saint Vincent", "🇻🇨", "Americas"),

        // Middle East
        WorldCountryEntry("AE", "UAE", "🇦🇪", "Middle East", isFeaturedQuickPick = true),
        WorldCountryEntry("QA", "Qatar", "🇶🇦", "Middle East", isFeaturedQuickPick = true),
        WorldCountryEntry("SA", "Saudi Arabia", "🇸🇦", "Middle East"),
        WorldCountryEntry("TR", "Turkey", "🇹🇷", "Middle East"),
        WorldCountryEntry("IL", "Israel", "🇮🇱", "Middle East"),
        WorldCountryEntry("PS", "Palestine", "🇵🇸", "Middle East"),
        WorldCountryEntry("JO", "Jordan", "🇯🇴", "Middle East"),
        WorldCountryEntry("LB", "Lebanon", "🇱🇧", "Middle East"),
        WorldCountryEntry("KW", "Kuwait", "🇰🇼", "Middle East"),
        WorldCountryEntry("BH", "Bahrain", "🇧🇭", "Middle East"),
        WorldCountryEntry("OM", "Oman", "🇴🇲", "Middle East"),
        WorldCountryEntry("IQ", "Iraq", "🇮🇶", "Middle East"),
        WorldCountryEntry("IR", "Iran", "🇮🇷", "Middle East"),
        WorldCountryEntry("SY", "Syria", "🇸🇾", "Middle East"),
        WorldCountryEntry("YE", "Yemen", "🇾🇪", "Middle East"),

        // Asia
        WorldCountryEntry("IN", "India", "🇮🇳", "Asia", isFeaturedQuickPick = true),
        WorldCountryEntry("JP", "Japan", "🇯🇵", "Asia", isFeaturedQuickPick = true),
        WorldCountryEntry("KR", "South Korea", "🇰🇷", "Asia", isFeaturedQuickPick = true),
        WorldCountryEntry("CN", "China", "🇨🇳", "Asia"),
        WorldCountryEntry("TW", "Taiwan", "🇹🇼", "Asia"),
        WorldCountryEntry("HK", "Hong Kong", "🇭🇰", "Asia"),
        WorldCountryEntry("PK", "Pakistan", "🇵🇰", "Asia"),
        WorldCountryEntry("BD", "Bangladesh", "🇧🇩", "Asia"),
        WorldCountryEntry("LK", "Sri Lanka", "🇱🇰", "Asia"),
        WorldCountryEntry("NP", "Nepal", "🇳🇵", "Asia"),
        WorldCountryEntry("BT", "Bhutan", "🇧🇹", "Asia"),
        WorldCountryEntry("MV", "Maldives", "🇲🇻", "Asia"),
        WorldCountryEntry("AF", "Afghanistan", "🇦🇫", "Asia"),
        WorldCountryEntry("ID", "Indonesia", "🇮🇩", "Asia"),
        WorldCountryEntry("MY", "Malaysia", "🇲🇾", "Asia"),
        WorldCountryEntry("SG", "Singapore", "🇸🇬", "Asia"),
        WorldCountryEntry("TH", "Thailand", "🇹🇭", "Asia"),
        WorldCountryEntry("VN", "Vietnam", "🇻🇳", "Asia"),
        WorldCountryEntry("PH", "Philippines", "🇵🇭", "Asia"),
        WorldCountryEntry("MM", "Myanmar", "🇲🇲", "Asia"),
        WorldCountryEntry("KH", "Cambodia", "🇰🇭", "Asia"),
        WorldCountryEntry("LA", "Laos", "🇱🇦", "Asia"),
        WorldCountryEntry("BN", "Brunei", "🇧🇳", "Asia"),
        WorldCountryEntry("TL", "Timor-Leste", "🇹🇱", "Asia"),
        WorldCountryEntry("MN", "Mongolia", "🇲🇳", "Asia"),
        WorldCountryEntry("KZ", "Kazakhstan", "🇰🇿", "Asia"),
        WorldCountryEntry("UZ", "Uzbekistan", "🇺🇿", "Asia"),
        WorldCountryEntry("KG", "Kyrgyzstan", "🇰🇬", "Asia"),
        WorldCountryEntry("TJ", "Tajikistan", "🇹🇯", "Asia"),
        WorldCountryEntry("TM", "Turkmenistan", "🇹🇲", "Asia"),
        WorldCountryEntry("AZ", "Azerbaijan", "🇦🇿", "Asia"),
        WorldCountryEntry("AM", "Armenia", "🇦🇲", "Asia"),
        WorldCountryEntry("GE", "Georgia", "🇬🇪", "Asia"),

        // Oceania
        WorldCountryEntry("AU", "Australia", "🇦🇺", "Oceania", isFeaturedQuickPick = true),
        WorldCountryEntry("NZ", "New Zealand", "🇳🇿", "Oceania"),
        WorldCountryEntry("FJ", "Fiji", "🇫🇯", "Oceania"),
        WorldCountryEntry("PG", "Papua New Guinea", "🇵🇬", "Oceania"),
        WorldCountryEntry("SB", "Solomon Islands", "🇸🇧", "Oceania"),
        WorldCountryEntry("VU", "Vanuatu", "🇻🇺", "Oceania"),
        WorldCountryEntry("WS", "Samoa", "🇼🇸", "Oceania"),
        WorldCountryEntry("TO", "Tonga", "🇹🇴", "Oceania"),
        WorldCountryEntry("KI", "Kiribati", "🇰🇮", "Oceania"),
        WorldCountryEntry("FM", "Micronesia", "🇫🇲", "Oceania"),
        WorldCountryEntry("MH", "Marshall Islands", "🇲🇭", "Oceania"),
        WorldCountryEntry("PW", "Palau", "🇵🇼", "Oceania"),
        WorldCountryEntry("NR", "Nauru", "🇳🇷", "Oceania"),
        WorldCountryEntry("TV", "Tuvalu", "🇹🇻", "Oceania")
    )

    val byCode: Map<String, WorldCountryEntry> =
        (listOf(ALL_NATIONS) + allCountries).associateBy { it.code.uppercase() }

    val featuredQuickPickCountries: List<WorldCountryEntry> =
        allCountries.filter { it.isFeaturedQuickPick }

    val regionOrder: List<String> = listOf(
        "East Africa",
        "Africa",
        "Europe",
        "Americas",
        "Middle East",
        "Asia",
        "Oceania"
    )

    fun findByCodeOrName(query: String): WorldCountryEntry? {
        val clean = query.trim()
        if (clean.isBlank()) return null
        byCode[clean.uppercase()]?.let { return it }
        if (clean.equals("UK", ignoreCase = true)) return byCode["GB"]
        if (clean.equals("USA", ignoreCase = true)) return byCode["US"]
        if (clean.equals("Korea", ignoreCase = true)) return byCode["KR"]
        return allCountries.firstOrNull {
            it.name.equals(clean, ignoreCase = true) ||
                it.iptvOrgSlug.equals(clean, ignoreCase = true)
        }
    }
}
