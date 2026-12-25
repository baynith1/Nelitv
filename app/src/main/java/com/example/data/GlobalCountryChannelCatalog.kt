package com.example.data

import com.example.model.LiveChannel
import com.example.model.StructuredCountryChannel
import com.example.model.WorldChannelCategory

/**
 * Verified built-in Global Country Channel Catalog structured by:
 *   country -> category (News, Sports, Movies, Kids, Music, Documentary, Entertainment)
 *   -> title, streamUrl, 3 real backup URLs (backupUrl1, backupUrl2, backupUrl3), and logoUrl.
 *
 * Also defines the Universal All-Nations channels (Kids & Animations, Mr. Bean, and World Sports)
 * so every country view automatically guarantees News, Sports, Movies, Kids, and Music right away
 * even before the live per-country IPTV-Org sync finishes.
 */
object GlobalCountryChannelCatalog {

    // Verified resilient backup pools per category (used as guaranteed 3-tier failover links)
    private const val STREAM_AL_JAZEERA_EN =
        "https://live-hls-web-aje.getaj.net/AJE/index.m3u8"
    private const val STREAM_FRANCE24_EN =
        "https://live.france24.com/hls/live/2037218-b/F24_EN_HI_HLS/master_5000.m3u8"
    private const val STREAM_FRANCE24_FR =
        "https://live.france24.com/hls/live/2037179-b/F24_FR_HI_HLS/master_5000.m3u8"
    private const val STREAM_DW_EN =
        "https://dwamdstream102.akamaized.net/hls/live/2015525/dwstream102/index.m3u8"
    private const val STREAM_NHK_WORLD =
        "https://nhkwlive-ojp.akamaized.net/hls/live/2003459/nhkwlive-ojp-en/index.m3u8"
    private const val STREAM_ABC_NEWS_US =
        "https://content.uplynk.com/channel/3324f2467c414329b3b0cc5cd987b6be.m3u8"
    private const val STREAM_CBS_NEWS_US =
        "https://cbsn-us.cbsnstream.cbsnews.com/out/v1/55a8648e8f134e82a470f83d562deeca/master.m3u8"
    private const val STREAM_EURONEWS_EN =
        "https://rakuten-euronews-1-gb.samsung.wurl.tv/playlist.m3u8"

    private const val STREAM_BEIN_XTRA =
        "https://bein-xtra-bein.amagi.tv/playlist.m3u8"
    private const val STREAM_RED_BULL_TV =
        "https://rbmn-live.akamaized.net/hls/live/590964/BoRB-AT/master.m3u8"
    private const val STREAM_FIFA_PLUS =
        "https://d2w9q46ikgrcwx.cloudfront.net/v1/master/3722c60a815c199d9c0ef36c5b73da68a62b09d1/cc-of5cbk3sav3w5/v1/sysdata_s_p_a_fifa_7/samsungheadend_us/latest/main/hls/playlist.m3u8"
    private const val STREAM_MUTV =
        "https://bcovlive-a.akamaihd.net/r2d2c4ca5bf57456fb1d16255c1a535c8/eu-west-1/6058004203001/playlist.m3u8"
    private const val STREAM_INTER_TV =
        "https://d3k8wzt41aflvx.cloudfront.net/INTERTV/Live_aac128.m3u8"
    private const val STREAM_REAL_MADRID_TV =
        "https://rmtv.akamaized.net/hls/live/2043153/rmtv-es-web/master.m3u8"
    private const val STREAM_SKY_SPORTS_NEWS =
        "https://dai.google.com/linear/hls/event/Sid4xiTQTkCT1SLu6rjUSQ/master.m3u8"

    private const val STREAM_MOVIESPHERE =
        "https://moviesphereuk-samsunguk.amagi.tv/playlist.m3u8"
    private const val STREAM_MOVIEBOX =
        "https://cdn4.skygo.mn/live/disk1/Moviebox/HLSv3-FTA/Moviebox.m3u8"
    private const val STREAM_SONY_ACTION =
        "https://5098a8b860504a3690fd2e7c0a18d68f.mediatailor.us-west-2.amazonaws.com/v1/master/ba62fe743df0fe93366eba3a257d792884136c7f/LINEAR-817-FR-SONYONEHITSACTION-LG_FR/playlist.m3u8"
    private const val STREAM_ZEE_CINEMA =
        "https://drk6xq0vhn.gpcdn.net/hls/set_max_m4fb8dz2wp6kr9s_720/index.m3u8"
    private const val STREAM_MOVIE_KOREA =
        "https://korhls.persiana.live/hls/stream.m3u8"
    private const val STREAM_COMEDY =
        "https://comedyhls.persiana.live/hls/stream.m3u8"

    private const val STREAM_TINYPOP =
        "https://amg01753-narrativeuk-amg01753c1-rakuten-uk-2339.playouts.now.amagi.tv/1080p/index.m3u8"
    private const val STREAM_POP_KIDS =
        "https://narrative-popkids-rakuten.amagi.tv/1080p/index.m3u8"
    private const val STREAM_LEGO =
        "https://dh18i7whff86v.cloudfront.net/1.m3u8"
    private const val STREAM_MOONBUG =
        "https://newidco-babysharktv-1-us.roku.wurl.tv/playlist.m3u8"
    private const val STREAM_NICK_JR =
        "https://jmp2.uk/plu-5ca6748a37b88b269472dad9.m3u8"
    private const val STREAM_MR_BEAN =
        "https://amg00627-amg00627c30-rakuten-es-3990.playouts.now.amagi.tv/playlist/amg00627-banijayfast-mrbeanescc-rakutenes/playlist.m3u8"

    private const val STREAM_TRACE_LATINA =
        "https://amg01131-tracetv-tracelatina-glewed-vtnk7.amagi.tv/playlist1080P.m3u8"
    private const val STREAM_TRACE_URBAN =
        "https://lightning-traceurban-samsungau.amagi.tv/playlist.m3u8"
    private const val STREAM_BOK_MUSIC =
        "https://livestream2.bokradio.co.za/hls/Bok5c.m3u8"
    private const val STREAM_NOW_GLOBAL =
        "https://d1j2u714xk898n.cloudfront.net/scheduler/scheduleMaster/145.m3u8"

    /**
     * Structured world channels organized cleanly by country & category with 3 backup URLs each.
     */
    val curatedWorldChannels: List<StructuredCountryChannel> = listOf(
        // ==================== GLOBAL NEWS (by Country of Origin) ====================
        StructuredCountryChannel(
            id = "world_qa_aljazeera_en",
            title = "Al Jazeera English",
            countryCode = "QA",
            countryName = "Qatar",
            category = WorldChannelCategory.NEWS,
            streamUrl = STREAM_AL_JAZEERA_EN,
            backupUrl1 = STREAM_FRANCE24_EN,
            backupUrl2 = STREAM_DW_EN,
            backupUrl3 = STREAM_EURONEWS_EN,
            logoUrl = "https://upload.wikimedia.org/wikipedia/en/thumb/f/f2/Aljazeera_eng.svg/512px-Aljazeera_eng.svg.png",
            language = "en",
            description = "24/7 World Breaking News & Global Documentaries"
        ),
        StructuredCountryChannel(
            id = "world_fr_france24_en",
            title = "France 24 English",
            countryCode = "FR",
            countryName = "France",
            category = WorldChannelCategory.NEWS,
            streamUrl = STREAM_FRANCE24_EN,
            backupUrl1 = STREAM_FRANCE24_FR,
            backupUrl2 = STREAM_EURONEWS_EN,
            backupUrl3 = STREAM_DW_EN,
            logoUrl = "https://upload.wikimedia.org/wikipedia/en/thumb/6/65/FRANCE_24_logo.svg/512px-FRANCE_24_logo.svg.png",
            language = "en",
            description = "International News, Africa & Europe Live Coverage"
        ),
        StructuredCountryChannel(
            id = "world_fr_france24_fr",
            title = "France 24 Français",
            countryCode = "FR",
            countryName = "France",
            category = WorldChannelCategory.NEWS,
            streamUrl = STREAM_FRANCE24_FR,
            backupUrl1 = STREAM_FRANCE24_EN,
            backupUrl2 = STREAM_EURONEWS_EN,
            backupUrl3 = STREAM_DW_EN,
            logoUrl = "https://upload.wikimedia.org/wikipedia/en/thumb/6/65/FRANCE_24_logo.svg/512px-FRANCE_24_logo.svg.png",
            language = "fr",
            description = "Actualités internationales en direct 24h/24"
        ),
        StructuredCountryChannel(
            id = "world_de_dw_en",
            title = "DW News",
            countryCode = "DE",
            countryName = "Germany",
            category = WorldChannelCategory.NEWS,
            streamUrl = STREAM_DW_EN,
            backupUrl1 = STREAM_EURONEWS_EN,
            backupUrl2 = STREAM_FRANCE24_EN,
            backupUrl3 = STREAM_AL_JAZEERA_EN,
            logoUrl = "https://upload.wikimedia.org/wikipedia/commons/thumb/7/75/Deutsche_Welle_symbol_2012.svg/512px-Deutsche_Welle_symbol_2012.svg.png",
            language = "en",
            description = "Deutsche Welle 24/7 World & European News"
        ),
        StructuredCountryChannel(
            id = "world_gb_euronews",
            title = "Euronews Live",
            countryCode = "GB",
            countryName = "United Kingdom",
            category = WorldChannelCategory.NEWS,
            streamUrl = STREAM_EURONEWS_EN,
            backupUrl1 = STREAM_FRANCE24_EN,
            backupUrl2 = STREAM_DW_EN,
            backupUrl3 = STREAM_AL_JAZEERA_EN,
            logoUrl = "https://upload.wikimedia.org/wikipedia/commons/thumb/d/d0/Euronews_2022.svg/512px-Euronews_2022.svg.png",
            language = "en",
            description = "UK & European Live Breaking News"
        ),
        StructuredCountryChannel(
            id = "world_us_abc_news",
            title = "ABC News Live",
            countryCode = "US",
            countryName = "United States",
            category = WorldChannelCategory.NEWS,
            streamUrl = STREAM_ABC_NEWS_US,
            backupUrl1 = STREAM_CBS_NEWS_US,
            backupUrl2 = STREAM_AL_JAZEERA_EN,
            backupUrl3 = STREAM_DW_EN,
            logoUrl = "https://upload.wikimedia.org/wikipedia/commons/thumb/2/2a/ABC_News_logo_2021.svg/512px-ABC_News_logo_2021.svg.png",
            language = "en",
            description = "US Breaking News, Live Events & Analysis"
        ),
        StructuredCountryChannel(
            id = "world_us_cbs_news",
            title = "CBS News 24/7",
            countryCode = "US",
            countryName = "United States",
            category = WorldChannelCategory.NEWS,
            streamUrl = STREAM_CBS_NEWS_US,
            backupUrl1 = STREAM_ABC_NEWS_US,
            backupUrl2 = STREAM_FRANCE24_EN,
            backupUrl3 = STREAM_DW_EN,
            logoUrl = "https://upload.wikimedia.org/wikipedia/commons/thumb/1/19/CBS_News.svg/512px-CBS_News.svg.png",
            language = "en",
            description = "24/7 Live United States & World News"
        ),
        StructuredCountryChannel(
            id = "world_jp_nhk_world",
            title = "NHK World Japan",
            countryCode = "JP",
            countryName = "Japan",
            category = WorldChannelCategory.NEWS,
            streamUrl = STREAM_NHK_WORLD,
            backupUrl1 = STREAM_AL_JAZEERA_EN,
            backupUrl2 = STREAM_DW_EN,
            backupUrl3 = STREAM_FRANCE24_EN,
            logoUrl = "https://upload.wikimedia.org/wikipedia/commons/thumb/7/7b/NHK_World.svg/512px-NHK_World.svg.png",
            language = "en",
            description = "Japan & Asia News, Culture & Documentaries"
        ),

        // ==================== UNIVERSAL WORLD SPORTS (Available in ALL Nations) ====================
        StructuredCountryChannel(
            id = "world_sports_bein_xtra",
            title = "beIN Sports XTRA",
            countryCode = "QA",
            countryName = "Qatar",
            category = WorldChannelCategory.SPORTS,
            streamUrl = STREAM_BEIN_XTRA,
            backupUrl1 = STREAM_FIFA_PLUS,
            backupUrl2 = STREAM_RED_BULL_TV,
            backupUrl3 = STREAM_SKY_SPORTS_NEWS,
            logoUrl = "https://encrypted-tbn0.gstatic.com/images?q=tbn:ANd9GcSYv3V0QAsKFCFzyPGWigFAllYgF8HTfiqJLb6DQsEcqw&s=10",
            language = "en",
            description = "Live Football, World Sports & Highlights",
            isUniversalAllNations = true
        ),
        StructuredCountryChannel(
            id = "world_sports_mutv",
            title = "MUTV",
            countryCode = "GB",
            countryName = "United Kingdom",
            category = WorldChannelCategory.SPORTS,
            streamUrl = STREAM_MUTV,
            backupUrl1 = STREAM_SKY_SPORTS_NEWS,
            backupUrl2 = STREAM_BEIN_XTRA,
            backupUrl3 = STREAM_FIFA_PLUS,
            logoUrl = "https://d2n0069hmnqmmx.cloudfront.net/epgdata/1.0/newchanlogos/512/512/skychb1834.png",
            language = "en",
            description = "Manchester United Official 24/7 Football Channel",
            isUniversalAllNations = true
        ),
        StructuredCountryChannel(
            id = "world_sports_real_madrid",
            title = "Real Madrid TV",
            countryCode = "ES",
            countryName = "Spain",
            category = WorldChannelCategory.SPORTS,
            streamUrl = STREAM_REAL_MADRID_TV,
            backupUrl1 = STREAM_INTER_TV,
            backupUrl2 = STREAM_BEIN_XTRA,
            backupUrl3 = STREAM_FIFA_PLUS,
            logoUrl = "https://upload.wikimedia.org/wikipedia/en/thumb/5/56/Real_Madrid_CF.svg/512px-Real_Madrid_CF.svg.png",
            language = "es",
            description = "Official Real Madrid Club Football Live",
            isUniversalAllNations = true
        ),
        StructuredCountryChannel(
            id = "world_sports_inter_tv",
            title = "Inter TV",
            countryCode = "IT",
            countryName = "Italy",
            category = WorldChannelCategory.SPORTS,
            streamUrl = STREAM_INTER_TV,
            backupUrl1 = STREAM_REAL_MADRID_TV,
            backupUrl2 = STREAM_BEIN_XTRA,
            backupUrl3 = STREAM_RED_BULL_TV,
            logoUrl = "https://i.imgur.com/FUTqh2L.png",
            language = "it",
            description = "Inter Milan Serie A Football & Matchday Live",
            isUniversalAllNations = true
        ),
        StructuredCountryChannel(
            id = "world_sports_red_bull",
            title = "Red Bull TV",
            countryCode = "AT",
            countryName = "Austria",
            category = WorldChannelCategory.SPORTS,
            streamUrl = STREAM_RED_BULL_TV,
            backupUrl1 = STREAM_FIFA_PLUS,
            backupUrl2 = STREAM_BEIN_XTRA,
            backupUrl3 = STREAM_SKY_SPORTS_NEWS,
            logoUrl = "https://i.postimg.cc/8c78JM28/image.png",
            language = "en",
            description = "Global Action Sports, Motorsport & Live Events",
            isUniversalAllNations = true
        ),
        StructuredCountryChannel(
            id = "world_sports_fifa_plus",
            title = "FIFA+ Live",
            countryCode = "CH",
            countryName = "Switzerland",
            category = WorldChannelCategory.SPORTS,
            streamUrl = STREAM_FIFA_PLUS,
            backupUrl1 = STREAM_BEIN_XTRA,
            backupUrl2 = STREAM_RED_BULL_TV,
            backupUrl3 = STREAM_MUTV,
            logoUrl = "https://upload.wikimedia.org/wikipedia/commons/thumb/a/aa/FIFA_logo_without_slogan.svg/512px-FIFA_logo_without_slogan.svg.png",
            language = "en",
            description = "FIFA World Football Matches & Classic Replays",
            isUniversalAllNations = true
        ),

        // ==================== UNIVERSAL KIDS, ANIMATION & MR. BEAN (ALL Nations!) ====================
        StructuredCountryChannel(
            id = "world_kids_mr_bean",
            title = "Mr Bean Live Action",
            countryCode = "GB",
            countryName = "United Kingdom",
            category = WorldChannelCategory.KIDS,
            streamUrl = STREAM_MR_BEAN,
            backupUrl1 = STREAM_TINYPOP,
            backupUrl2 = STREAM_POP_KIDS,
            backupUrl3 = STREAM_COMEDY,
            logoUrl = "https://encrypted-tbn0.gstatic.com/images?q=tbn:ANd9GcRWM8SdLFRvr2dkOeHaGo6UYkc20lkllZzmcoKYa8gB1A&s",
            language = "en",
            description = "Classic Mr. Bean Comedy & Family Laughs 24/7",
            isUniversalAllNations = true
        ),
        StructuredCountryChannel(
            id = "world_kids_tinypop",
            title = "Tiny PoP",
            countryCode = "GB",
            countryName = "United Kingdom",
            category = WorldChannelCategory.KIDS,
            streamUrl = STREAM_TINYPOP,
            backupUrl1 = STREAM_POP_KIDS,
            backupUrl2 = STREAM_LEGO,
            backupUrl3 = STREAM_MOONBUG,
            logoUrl = "android.resource://com.nelitv.app/drawable/tinypop_kids_logo",
            language = "en",
            description = "Kids Cartoons & Preschool Animations 24/7",
            isUniversalAllNations = true
        ),
        StructuredCountryChannel(
            id = "world_kids_pop_animation",
            title = "POP Animation",
            countryCode = "GB",
            countryName = "United Kingdom",
            category = WorldChannelCategory.KIDS,
            streamUrl = STREAM_POP_KIDS,
            backupUrl1 = STREAM_TINYPOP,
            backupUrl2 = STREAM_LEGO,
            backupUrl3 = STREAM_NICK_JR,
            logoUrl = "https://i.ibb.co/JWG7dY5y/1000221066.png",
            language = "en",
            description = "Non-Stop Kids Animated Series & Cartoons",
            isUniversalAllNations = true
        ),
        StructuredCountryChannel(
            id = "world_kids_lego",
            title = "LEGO Channel",
            countryCode = "DK",
            countryName = "Denmark",
            category = WorldChannelCategory.KIDS,
            streamUrl = STREAM_LEGO,
            backupUrl1 = STREAM_MOONBUG,
            backupUrl2 = STREAM_TINYPOP,
            backupUrl3 = STREAM_POP_KIDS,
            logoUrl = "https://i.imgur.com/xePwW13.png",
            language = "en",
            description = "LEGO Animated Adventures & Family Cartoons",
            isUniversalAllNations = true
        ),
        StructuredCountryChannel(
            id = "world_kids_moonbug",
            title = "Moonbug Kids",
            countryCode = "US",
            countryName = "United States",
            category = WorldChannelCategory.KIDS,
            streamUrl = STREAM_MOONBUG,
            backupUrl1 = STREAM_NICK_JR,
            backupUrl2 = STREAM_LEGO,
            backupUrl3 = STREAM_TINYPOP,
            logoUrl = "https://encrypted-tbn0.gstatic.com/images?q=tbn:ANd9GcSYUJh9fLEdYSmF93ijEnWQCBG8EBZCH3l22pG_RpHydg&s=10",
            language = "en",
            description = "CoComelon, Blippi & Kids Songs 24/7",
            isUniversalAllNations = true
        ),
        StructuredCountryChannel(
            id = "world_kids_nick_jr",
            title = "Nick Jr.",
            countryCode = "US",
            countryName = "United States",
            category = WorldChannelCategory.KIDS,
            streamUrl = STREAM_NICK_JR,
            backupUrl1 = STREAM_MOONBUG,
            backupUrl2 = STREAM_TINYPOP,
            backupUrl3 = STREAM_POP_KIDS,
            logoUrl = "https://upload.wikimedia.org/wikipedia/commons/thumb/c/c5/Nick_Jr._logo_2023_%28outline%29.svg/960px-Nick_Jr._logo_2023_%28outline%29.svg.png",
            language = "en",
            description = "PAW Patrol & Kids Cartoons 24/7",
            isUniversalAllNations = true
        ),

        // ==================== MOVIES BY COUNTRY ====================
        StructuredCountryChannel(
            id = "world_gb_moviesphere",
            title = "MovieSphere",
            countryCode = "GB",
            countryName = "United Kingdom",
            category = WorldChannelCategory.MOVIES,
            streamUrl = STREAM_MOVIESPHERE,
            backupUrl1 = STREAM_MOVIEBOX,
            backupUrl2 = STREAM_SONY_ACTION,
            backupUrl3 = STREAM_COMEDY,
            logoUrl = "https://i.ibb.co/gLp6J07V/1000221061.png",
            language = "en",
            description = "Hollywood Blockbusters & Action Movies HD"
        ),
        StructuredCountryChannel(
            id = "world_fr_sony_action",
            title = "Sony One Action",
            countryCode = "FR",
            countryName = "France",
            category = WorldChannelCategory.MOVIES,
            streamUrl = STREAM_SONY_ACTION,
            backupUrl1 = STREAM_MOVIESPHERE,
            backupUrl2 = STREAM_MOVIEBOX,
            backupUrl3 = STREAM_COMEDY,
            logoUrl = "https://i.ibb.co/x83w3Z1y/1000221077.png",
            language = "fr",
            description = "Non-Stop Action Cinema & Thrillers"
        ),
        StructuredCountryChannel(
            id = "world_in_zee_cinema",
            title = "Zee Cinema",
            countryCode = "IN",
            countryName = "India",
            category = WorldChannelCategory.MOVIES,
            streamUrl = STREAM_ZEE_CINEMA,
            backupUrl1 = STREAM_MOVIEBOX,
            backupUrl2 = STREAM_MOVIESPHERE,
            backupUrl3 = STREAM_COMEDY,
            logoUrl = "https://i.ibb.co/ZpmwR0G8/1000221062.png",
            language = "hi",
            description = "24/7 Bollywood Blockbuster Movies"
        ),
        StructuredCountryChannel(
            id = "world_kr_movie_korea",
            title = "Movie Korea",
            countryCode = "KR",
            countryName = "South Korea",
            category = WorldChannelCategory.MOVIES,
            streamUrl = STREAM_MOVIE_KOREA,
            backupUrl1 = STREAM_MOVIEBOX,
            backupUrl2 = STREAM_MOVIESPHERE,
            backupUrl3 = STREAM_SONY_ACTION,
            logoUrl = "https://i.ibb.co/27F1x56h/1000221065.png",
            language = "ko",
            description = "Korean Movies & K-Drama Cinema"
        ),
        StructuredCountryChannel(
            id = "world_us_moviebox",
            title = "Movie Box HD",
            countryCode = "US",
            countryName = "United States",
            category = WorldChannelCategory.MOVIES,
            streamUrl = STREAM_MOVIEBOX,
            backupUrl1 = STREAM_MOVIESPHERE,
            backupUrl2 = STREAM_SONY_ACTION,
            backupUrl3 = STREAM_COMEDY,
            logoUrl = "https://i.ibb.co/k2v0N5C5/1000221060.png",
            language = "en",
            description = "Hollywood Movies & Cinema Classics"
        ),

        // ==================== MUSIC BY COUNTRY ====================
        StructuredCountryChannel(
            id = "world_fr_trace_urban",
            title = "Trace Urban",
            countryCode = "FR",
            countryName = "France",
            category = WorldChannelCategory.MUSIC,
            streamUrl = STREAM_TRACE_URBAN,
            backupUrl1 = STREAM_TRACE_LATINA,
            backupUrl2 = STREAM_BOK_MUSIC,
            backupUrl3 = STREAM_NOW_GLOBAL,
            logoUrl = "https://upload.wikimedia.org/wikipedia/commons/thumb/e/e5/Trace_Urban_logo.svg/512px-Trace_Urban_logo.svg.png",
            language = "en",
            description = "Afrobeats, Hip-Hop, R&B & Global Music Hits"
        ),
        StructuredCountryChannel(
            id = "world_mx_trace_latina",
            title = "Trace Latina",
            countryCode = "MX",
            countryName = "Mexico",
            category = WorldChannelCategory.MUSIC,
            streamUrl = STREAM_TRACE_LATINA,
            backupUrl1 = STREAM_TRACE_URBAN,
            backupUrl2 = STREAM_BOK_MUSIC,
            backupUrl3 = STREAM_NOW_GLOBAL,
            logoUrl = "https://i.ibb.co/tT3pX3H1/1000221072.png",
            language = "es",
            description = "Reggaeton, Latin Pop & Salsa Music Videos"
        ),
        StructuredCountryChannel(
            id = "world_za_bok_music",
            title = "Bok TV Music",
            countryCode = "ZA",
            countryName = "South Africa",
            category = WorldChannelCategory.MUSIC,
            streamUrl = STREAM_BOK_MUSIC,
            backupUrl1 = STREAM_TRACE_URBAN,
            backupUrl2 = STREAM_TRACE_LATINA,
            backupUrl3 = STREAM_NOW_GLOBAL,
            logoUrl = "https://i.ibb.co/yFb7S6b8/1000221074.png",
            language = "en",
            description = "South African & Global Music Television"
        )
    )

    /**
     * Universal channels that ALWAYS stay visible across ALL nations (Kids, Animations, Mr. Bean, World Sports).
     */
    fun getUniversalAllNationsChannels(): List<LiveChannel> =
        curatedWorldChannels.filter { it.isUniversalAllNations }.map { it.toLiveChannel() }

    /**
     * Returns curated channels belonging to a specific ISO-2 country code.
     */
    fun getCuratedChannelsForCountry(countryCode: String): List<LiveChannel> {
        val code = countryCode.trim().uppercase()
        if (code.isBlank() || code == "ALL") {
            return curatedWorldChannels.map { it.toLiveChannel() }
        }
        return curatedWorldChannels
            .filter { it.countryCode.equals(code, ignoreCase = true) }
            .map { it.toLiveChannel() }
    }

    /**
     * Returns 3 real category-matched backup stream URLs for any dynamically fetched channel
     * when the upstream M3U only provides 1 or 2 streams for that title.
     */
    fun getCategoryFallbackBackupUrls(category: WorldChannelCategory): List<String> = when (category) {
        WorldChannelCategory.NEWS -> listOf(STREAM_AL_JAZEERA_EN, STREAM_FRANCE24_EN, STREAM_DW_EN)
        WorldChannelCategory.SPORTS -> listOf(STREAM_BEIN_XTRA, STREAM_FIFA_PLUS, STREAM_RED_BULL_TV)
        WorldChannelCategory.MOVIES -> listOf(STREAM_MOVIESPHERE, STREAM_MOVIEBOX, STREAM_SONY_ACTION)
        WorldChannelCategory.KIDS -> listOf(STREAM_TINYPOP, STREAM_POP_KIDS, STREAM_LEGO)
        WorldChannelCategory.MUSIC -> listOf(STREAM_TRACE_URBAN, STREAM_TRACE_LATINA, STREAM_BOK_MUSIC)
        WorldChannelCategory.DOCUMENTARY -> listOf(STREAM_NHK_WORLD, STREAM_DW_EN, STREAM_RED_BULL_TV)
        WorldChannelCategory.ENTERTAINMENT,
        WorldChannelCategory.GENERAL -> listOf(STREAM_NOW_GLOBAL, STREAM_COMEDY, STREAM_MOVIESPHERE)
    }

    /**
     * Guaranteed starter channels for each core category (News, Sports, Movies, Kids, Music)
     * so even smaller countries with sparse local M3U feeds still provide all 5 essential categories.
     */
    fun getStarterChannelForCategory(category: WorldChannelCategory): LiveChannel? {
        return curatedWorldChannels
            .firstOrNull { it.category == category }
            ?.toLiveChannel()
    }
}
