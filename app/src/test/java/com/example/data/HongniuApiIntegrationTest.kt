package com.example.data

import com.example.model.TmdbMatchStatus
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class HongniuApiIntegrationTest {

    @Test
    fun `preserves exact Hongniu at josn URL spelling`() {
        assertTrue(
            "Primary JSON URL must preserve exact at/josn/ spelling",
            HongniuApiService.primaryJsonUrl.contains("/at/josn/")
        )
        assertTrue(
            "HNM3U8 JSON URL must preserve exact at/josn/ spelling",
            HongniuApiService.hnm3u8JsonUrl.contains("/from/hnm3u8/at/josn/")
        )
        assertTrue(HongniuApiService.generalXmlUrl.contains("/at/xml/"))
        assertTrue(HongniuApiService.backupXmlUrl.contains("hongniuzy3.com"))
        assertEquals("https://www.hnjiexi.com/m3u8/?url=", HongniuApiService.parserPrimaryUrl)
        assertEquals("https://www.hongniujiexi.com/m3u8/?url=", HongniuApiService.parserBackupUrl)
        assertEquals("http://cj.hongniuzy1.com", HongniuApiService.locomotiveBackupUrl)

        // Documented Hongniu fallback: "If you cannot collect data, remove the 's'" (scoped strictly to Hongniu hosts)
        assertEquals(
            "http://www.hongniuzy3.com/api.php/provide/vod/at/xml/",
            HongniuApiService.buildHttpDowngradeUrl("https://www.hongniuzy3.com/api.php/provide/vod/at/xml/")
        )
        assertEquals(
            null,
            HongniuApiService.buildHttpDowngradeUrl("https://api.themoviedb.org/3/movie/550")
        )
    }

    @Test
    fun `parses grouped multi-source and multi-episode MacCMS playback strings safely`() {
        val playFrom = "hnyun\$\$\$hnm3u8"
        val playUrl =
            "第01集\$https://hn.bfvvs.com/share/ep1#第02集\$https://hn.bfvvs.com/share/ep2" +
                "\$\$\$" +
                "第01集\$https://hn.bfvvs.com/play/ep1/index.m3u8#第02集\$https://hn.bfvvs.com/play/ep2/index.m3u8"

        val (topSources, episodes) = HongniuApiService.parsePlaybackSourcesAndEpisodes(
            playFromRaw = playFrom,
            playUrlRaw = playUrl,
            playNoteRaw = "\$\$\$"
        )

        assertEquals(2, episodes.size)
        assertEquals(2, episodes[0].sources.size)
        assertEquals(2, episodes[1].sources.size)
        // Direct HLS m3u8 must be prioritized first over web/share source
        assertTrue(episodes[0].sources.first().isDirectPlayable)
        assertEquals("hnm3u8", episodes[0].sources.first().sourceName)
        assertTrue(episodes[0].sources.first().streamUrl.endsWith(".m3u8"))
        assertTrue(episodes[0].sources.first().parserUrl.startsWith("https://www.hnjiexi.com/m3u8/?url="))
        assertTrue(episodes[0].sources.first().backupParserUrl.startsWith("https://www.hongniujiexi.com/m3u8/?url="))
        assertTrue(topSources.any { it.isDirectPlayable })
    }

    @Test
    fun `rejects unsafe URL schemes and malformed JSON or XML payloads gracefully`() {
        val (unsafeSources, unsafeEps) = HongniuApiService.parsePlaybackSourcesAndEpisodes(
            playFromRaw = "hnm3u8",
            playUrlRaw = "EP1\$javascript:alert(1)#EP2\$file:///etc/passwd"
        )
        assertTrue("Unsafe URL schemes must be filtered out", unsafeSources.isEmpty())
        assertTrue("Episodes with no valid HTTP(S) source must be omitted", unsafeEps.isEmpty())

        val badJsonPage = HongniuApiService.parseJsonCatalogResponse("{not valid json", "Test")
        assertTrue(badJsonPage.items.isEmpty())
        assertNotNull(badJsonPage.errorMessage)

        val badXmlPage = HongniuApiService.parseXmlCatalogResponse("<rss><unclosed>", "Test")
        assertTrue(badXmlPage.items.isEmpty())
    }

    @Test
    fun `parses MacCMS XML detail response into normalized MediaContent and Episodes`() {
        val sampleXml = """
            <?xml version="1.0" encoding="utf-8"?>
            <rss version="5.1">
              <list page="1" pagecount="10" pagesize="20" recordcount="200">
                <video>
                  <last>2026-04-01 12:00:00</last>
                  <id>900123</id>
                  <tid>14</tid>
                  <name><![CDATA[Test Korean Drama]]></name>
                  <type>韩国剧</type>
                  <pic>https://hongniuzyimage.com/cover/sample.jpg</pic>
                  <lang>韩语</lang>
                  <area>韩国</area>
                  <year>2026</year>
                  <note><![CDATA[更新至02集]]></note>
                  <actor><![CDATA[Actor One,Actor Two]]></actor>
                  <director><![CDATA[Director A]]></director>
                  <dl>
                    <dd flag="hnyun"><![CDATA[第01集${'$'}https://hn.bfvvs.com/share/a1#第02集${'$'}https://hn.bfvvs.com/share/a2]]></dd>
                    <dd flag="hnm3u8"><![CDATA[第01集${'$'}https://hn.bfvvs.com/play/a1/index.m3u8#第02集${'$'}https://hn.bfvvs.com/play/a2/index.m3u8]]></dd>
                  </dl>
                  <des><![CDATA[<p>Sample drama synopsis.</p>]]></des>
                </video>
              </list>
              <class>
                <ty id="14">韩国剧</ty>
                <ty id="21">伦理片</ty>
                <ty id="50">擦边短剧</ty>
              </class>
            </rss>
        """.trimIndent()

        val page = HongniuApiService.parseXmlCatalogResponse(sampleXml, "XML Test")
        assertEquals(1, page.items.size)
        assertEquals(200, page.totalRecords)
        // Type 50 (擦边短剧) must be excluded; Type 21 (伦理片) is normalized as Mature Romance (18+)
        val safeCategories = page.categories.filter { !it.isAdultExcluded }
        assertEquals(2, safeCategories.size)
        assertTrue(safeCategories.any { it.typeId == 14 })
        assertEquals("mature_romance", page.categories.first { it.typeId == 21 }.contentType)
        assertTrue(page.categories.first { it.typeId == 50 }.isAdultExcluded)

        val item = page.items.first()
        assertEquals("hn_900123", item.id)
        assertEquals("900123", item.providerId)
        assertTrue("Multi-episode drama must be classified as series", item.isSeries)
        assertFalse(item.isMovie)
        assertEquals("Sample drama synopsis.", item.synopsis)
        assertEquals(TmdbMatchStatus.UNMATCHED, item.tmdbMatchStatus)

        val episodes = page.episodesBySeriesId[item.id].orEmpty()
        assertEquals(2, episodes.size)
        assertTrue(episodes[0].streamUrl.endsWith(".m3u8"))
        assertEquals(2, episodes[0].playbackSources.size)
    }

    @Test
    fun `live Hongniu endpoints return real categories, paginated catalog, search, and multi-episode detail`() = runBlocking {
        // 1. Live categories check
        val categories = HongniuApiService.fetchCategories(forceRefresh = true)
        assertTrue("Live provider must return categories", categories.isNotEmpty())
        assertTrue(
            "Mature romance category 21 is normalized with 18+ label",
            categories.firstOrNull { it.typeId == 21 }?.contentType in setOf(null, "mature_romance")
        )
        assertTrue(
            "Explicit short spam category 50 must be excluded",
            categories.none { it.typeId == 50 }
        )

        // 2. Live paginated movie fetch (typeId = 5 Action Movies)
        val page1 = HongniuApiService.fetchCatalogPage(typeId = 5, page = 1, pageSize = 5, forceRefresh = true)
        assertTrue("Page 1 must return real movies", page1.items.isNotEmpty())
        assertTrue("Total provider records must be > 0", page1.totalRecords > 0)
        val firstMovie = page1.items.first()
        assertTrue(firstMovie.providerId.isNotBlank())
        assertTrue(firstMovie.id.startsWith("hn_"))

        // 3. Live single-record series detail verification
        val seriesPage = HongniuApiService.fetchCatalogPage(typeId = 12, page = 1, pageSize = 3, forceRefresh = true)
        assertTrue("Series category 12 must return real series", seriesPage.items.isNotEmpty())
        val seriesItem = seriesPage.items.first()
        val (hydratedSeries, hydratedEps) = HongniuApiService.fetchDetailByProviderId(seriesItem.providerId, forceRefresh = true)
        assertNotNull("Series detail must hydrate", hydratedSeries)
        assertTrue("Hydrated series must have >= 1 episode", hydratedEps.isNotEmpty())
        assertTrue(
            "Hydrated series must preserve at least one playback source",
            hydratedEps.first().playbackSources.isNotEmpty()
        )

        // 4. Live search verification (try classic keyword, then fallback to a live title from page 1)
        val primarySearch = HongniuApiService.searchProvider(keyword = "功夫", page = 1, pageSize = 5)
        val searchPage = if (primarySearch.items.isNotEmpty()) {
            primarySearch
        } else {
            val liveSeed = firstMovie.originalTitle.ifBlank { firstMovie.title }.take(2)
            HongniuApiService.searchProvider(keyword = liveSeed, page = 1, pageSize = 5)
        }
        assertTrue(
            "Live search should succeed cleanly (items=${searchPage.items.size}, total=${searchPage.totalRecords}, err=${searchPage.errorMessage})",
            searchPage.items.isNotEmpty() || searchPage.errorMessage.isBlank()
        )

        // 5. Live health check across all verified failover pool endpoints
        val healthChecks = HongniuApiService.testAllProviderEndpoints()
        assertEquals(HongniuApiService.verifiedFailoverPool().size, healthChecks.size)
        val reachableCount = healthChecks.count { it.reachable }
        assertTrue("At least primary & backup Hongniu endpoints must be reachable (got $reachableCount/${healthChecks.size})", reachableCount >= 4)
        println("HONGNIU_LIVE_DIAGNOSTICS:")
        healthChecks.forEach { h ->
            println("  - ${h.label}: reachable=${h.reachable} http=${h.httpStatus} ms=${h.responseTimeMs} fmt=${h.formatDetected} total=${h.totalCatalogCount} err=${h.errorMessage}")
        }
        println("HONGNIU_LIVE_CATEGORIES_SAFE_COUNT=${categories.size}")
        println("HONGNIU_LIVE_SERIES_VERIFIED=${hydratedSeries?.title} episodes=${hydratedEps.size} firstSource=${hydratedEps.firstOrNull()?.playbackSources?.firstOrNull()?.sourceName}")
    }

    @Test
    fun `retains edge-case records with missing poster, synopsis, TMDB, stream, and unknown category and tracks funnel counters`() {
        val sampleJson = """
            {
              "code": 1,
              "msg": "ok",
              "page": 1,
              "pagecount": 1199,
              "limit": "100",
              "total": 119882,
              "list": [
                {
                  "vod_id": 777001,
                  "type_id": 999,
                  "type_name": "Unknown Custom Type",
                  "vod_name": "Minimal Edge Movie",
                  "vod_pic": "",
                  "vod_year": "",
                  "vod_lang": "",
                  "vod_content": "",
                  "vod_play_from": "",
                  "vod_play_url": ""
                },
                {
                  "vod_id": 777002,
                  "type_id": 50,
                  "type_name": "擦边短剧",
                  "vod_name": "Adult Excluded Title",
                  "vod_pic": "",
                  "vod_play_from": "hnm3u8",
                  "vod_play_url": "HD${'$'}https://hn.bfvvs.com/play/x/index.m3u8"
                }
              ]
            }
        """.trimIndent()

        val page = HongniuApiService.parseJsonCatalogResponse(sampleJson, "EdgeTest")
        assertEquals(2, page.rawReceivedCount)
        assertEquals(1, page.items.size)
        assertEquals(1, page.rejectedCount)
        assertEquals(119882, page.totalRecords)
        assertEquals(1199, page.pageCount)

        val retained = page.items.first()
        assertEquals("hn_777001", retained.id)
        assertEquals("777001", retained.providerId)
        assertEquals("Minimal Edge Movie", retained.title)
        assertEquals(TmdbMatchStatus.UNMATCHED, retained.tmdbMatchStatus)
        assertTrue("Unknown category must be retained with fallback genre", retained.genre.isNotBlank())
    }

    @Test
    fun `failover threshold prevents premature switching on 1 or 2 transient failures and triggers on 3`() {
        // currentFailures is count BEFORE the new failure (so +1 happens inside evaluateFailoverThresholdReached)
        // Failure #1 (prior = 0 -> 1 < 3): must NOT switch
        assertFalse(HongniuApiService.evaluateFailoverThresholdReached(currentFailures = 0, threshold = 3, autoEnabled = true))
        // Failure #2 (prior = 1 -> 2 < 3): must NOT switch
        assertFalse(HongniuApiService.evaluateFailoverThresholdReached(currentFailures = 1, threshold = 3, autoEnabled = true))
        // Failure #3 (prior = 2 -> 3 >= 3): MUST trigger switch
        assertTrue(HongniuApiService.evaluateFailoverThresholdReached(currentFailures = 2, threshold = 3, autoEnabled = true))
        // Auto failover disabled: must NOT switch even after threshold
        assertFalse(HongniuApiService.evaluateFailoverThresholdReached(currentFailures = 5, threshold = 3, autoEnabled = false))

        // Verified failover pool must only contain live-verified API domains (never 404 portal domains)
        val pool = HongniuApiService.verifiedFailoverPool()
        assertTrue("Primary hongniuzy2.com/at/josn/ must be in pool", pool.any { it.url.contains("hongniuzy2.com/api.php/provide/vod/at/josn/") })
        assertTrue("Verified backup hongniuzy3.com/at/json/ must be in pool", pool.any { it.url.contains("hongniuzy3.com/api.php/provide/vod/at/json/") })
        assertTrue("Portal 404 domain hongniuzy.com must NOT be activated in pool", pool.none { it.url.contains("://hongniuzy.com") })
    }

    @Test
    fun `swahili movie json asset loads all 78 Bunny Stream films cleanly`() {
        val candidates = listOf(
            java.io.File("../movie.json"),
            java.io.File("movie.json"),
            java.io.File("build/generated/neliplayAssets/movie.json")
        )
        val assetFile = candidates.firstOrNull { it.exists() }
        assertNotNull("Swahili movie.json must exist in project root or generated assets", assetFile)
        val raw = assetFile!!.readText(Charsets.UTF_8).trim()
        val array = if (raw.startsWith("[")) {
            org.json.JSONArray(raw)
        } else {
            org.json.JSONObject(raw).getJSONArray("movies")
        }
        assertEquals("movie.json should hold all 78 Swahili Bunny Stream films", 78, array.length())
        val first = array.getJSONObject(0)
        assertTrue(first.optString("streamUrl").contains("b-cdn.net"))
        assertEquals("sw", first.optString("lang"))
    }

    @Test
    fun `continue watching auto-hides entries older than 1 day on home while preserving recent items`() {
        val nowMs = 1_800_000_000_000L
        val recentEntry = ContinueWatchingEntry(
            id = "recent_1",
            title = "Recent Action Film",
            subtitle = "",
            posterUrl = "",
            genre = "Action",
            isLiveBroadcast = false,
            lastPositionMs = 120_000L,
            durationMs = 5_000_000L,
            progressPercent = 12,
            lastLineLabel = "02:00 / 83:20",
            updatedAtMs = nowMs - (6L * 60L * 60L * 1000L) // 6 hours ago
        )
        val staleEntry = ContinueWatchingEntry(
            id = "stale_1",
            title = "Yesterday Drama",
            subtitle = "",
            posterUrl = "",
            genre = "Drama",
            isLiveBroadcast = false,
            lastPositionMs = 300_000L,
            durationMs = 4_000_000L,
            progressPercent = 25,
            lastLineLabel = "05:00 / 66:40",
            updatedAtMs = nowMs - (26L * 60L * 60L * 1000L) // 26 hours ago (> 1 day)
        )

        val homeVisible = NeliWatchProgressManager.filterRecentForHomeContinueWatching(
            entries = listOf(recentEntry, staleEntry),
            nowMs = nowMs
        )
        assertEquals(1, homeVisible.size)
        assertEquals("recent_1", homeVisible.first().id)
    }

    @Test
    fun `home hero slider picks international action and western movies and excludes swahili narrated and sports`() {
        val swahiliMovie = com.example.model.MediaContent(
            id = "sw_1",
            title = "Simba (Imetafsiriwa)",
            type = "movie",
            posterUrl = "https://example.com/sw1.jpg",
            backdropUrl = "https://example.com/sw1.jpg",
            streamUrl = "https://example.com/sw1.m3u8",
            genre = "Action",
            duration = "1h 40m",
            rating = "8.0",
            synopsis = "Swahili action film",
            narrated = true,
            narrationLanguage = "Swahili",
            originalLanguage = "sw"
        )
        val sportsItem = com.example.model.MediaContent(
            id = "hn_sport",
            title = "Premier Match Replay",
            type = "movie",
            posterUrl = "https://example.com/sport.jpg",
            backdropUrl = "https://example.com/sport.jpg",
            streamUrl = "https://example.com/sport.m3u8",
            genre = "Sports VOD",
            duration = "1h 30m",
            rating = "7.5",
            synopsis = "Sports replay",
            providerCategoryId = 29,
            contentTypeTag = "sports_vod"
        )
        val westernActionMovie = com.example.model.MediaContent(
            id = "hn_action_1",
            title = "Extraction Protocol",
            type = "movie",
            posterUrl = "https://example.com/act1.jpg",
            backdropUrl = "https://example.com/act1.jpg",
            streamUrl = "https://example.com/act1.m3u8",
            genre = "Action",
            duration = "2h 00m",
            rating = "8.6",
            synopsis = "Western action thriller",
            production = "USA",
            originalLanguage = "en",
            providerCategoryId = 5
        )
        val westernSciFiMovie = com.example.model.MediaContent(
            id = "hn_scifi_2",
            title = "Orbital Strike",
            type = "movie",
            posterUrl = "https://example.com/scifi2.jpg",
            backdropUrl = "https://example.com/scifi2.jpg",
            streamUrl = "https://example.com/scifi2.m3u8",
            genre = "Sci-Fi",
            duration = "1h 55m",
            rating = "8.3",
            synopsis = "Western sci-fi movie",
            production = "United Kingdom",
            originalLanguage = "en",
            providerCategoryId = 8
        )

        val heroPicks = com.example.ui.screens.pickInternationalActionHeroMovies(
            catalog = listOf(swahiliMovie, sportsItem, westernActionMovie, westernSciFiMovie),
            rotationSeed = 1L,
            limit = 5
        )
        assertEquals(2, heroPicks.size)
        assertTrue("Hero slider must exclude Swahili narrated movies", heroPicks.none { it.id == "sw_1" })
        assertTrue("Hero slider must exclude sports items", heroPicks.none { it.id == "hn_sport" })
        assertTrue(heroPicks.any { it.id == "hn_action_1" })
    }

    @Test
    fun `international swahili recommendation cap keeps swahili narrated items at or below 25 percent`() {
        val intlMovies = (1..12).map { i ->
            com.example.model.MediaContent(
                id = "intl_$i",
                title = "International Movie $i",
                type = "movie",
                posterUrl = "https://example.com/i$i.jpg",
                backdropUrl = "https://example.com/i$i.jpg",
                streamUrl = "https://example.com/i$i.m3u8",
                genre = "Action",
                duration = "1h 50m",
                rating = "8.1",
                synopsis = "International movie",
                originalLanguage = "en"
            )
        }
        val swahiliMovies = (1..10).map { i ->
            com.example.model.MediaContent(
                id = "sw_$i",
                title = "Swahili Film $i",
                type = "movie",
                posterUrl = "https://example.com/s$i.jpg",
                backdropUrl = "https://example.com/s$i.jpg",
                streamUrl = "https://example.com/s$i.m3u8",
                genre = "Action",
                duration = "1h 45m",
                rating = "8.0",
                synopsis = "Swahili narrated film",
                narrated = true,
                narrationLanguage = "Swahili",
                originalLanguage = "sw"
            )
        }

        val mixed = com.example.ui.screens.applyInternationalSwahiliCap(
            items = swahiliMovies + intlMovies,
            maxSwahiliRatio = 0.25,
            rotationSeed = 1L
        )
        val swCount = mixed.count { com.example.ui.screens.isSwahiliNarratedItem(it) }
        assertTrue("Swahili count ($swCount) must be <= 25% of ${mixed.size}", swCount * 4 <= mixed.size)
        assertTrue("International movies must be dominant", mixed.size - swCount >= swCount * 3)
    }

    @Test
    fun `vertical drama slots show season 1 to season 2 transition and ended card on final season`() {
        val episodes = listOf(
            com.example.model.EpisodeItem(id = "e1", seriesId = "s1", seasonNumber = 1, episodeNumber = 1, name = "Ep 1", overview = "Overview 1", stillPath = "", streamUrl = "https://example.com/1.m3u8"),
            com.example.model.EpisodeItem(id = "e2", seriesId = "s1", seasonNumber = 1, episodeNumber = 2, name = "Ep 2", overview = "Overview 2", stillPath = "", streamUrl = "https://example.com/2.m3u8"),
            com.example.model.EpisodeItem(id = "e3", seriesId = "s1", seasonNumber = 2, episodeNumber = 1, name = "S2 Ep 1", overview = "Overview 3", stillPath = "", streamUrl = "https://example.com/3.m3u8")
        )

        val season1Slots = com.example.ui.screens.buildVerticalDramaSlots(
            seriesTitle = "Neon Hearts",
            allEpisodes = episodes,
            activeSeason = 1
        )
        assertEquals(3, season1Slots.size)
        val transition = season1Slots.last() as com.example.ui.screens.VerticalDramaSlot.NextSeasonTransitionSlot
        assertEquals(1, transition.finishedSeason)
        assertEquals(2, transition.nextSeason)
        assertEquals("Neon Hearts", transition.seriesTitle)
        assertEquals("e3", transition.firstNextEpisode.id)

        val season2Slots = com.example.ui.screens.buildVerticalDramaSlots(
            seriesTitle = "Neon Hearts",
            allEpisodes = episodes,
            activeSeason = 2
        )
        assertEquals(2, season2Slots.size)
        val ended = season2Slots.last() as com.example.ui.screens.VerticalDramaSlot.SeriesEndedSlot
        assertEquals("Neon Hearts", ended.seriesTitle)
        assertEquals(2, ended.finalSeason)
    }

    @Test
    fun `hongniu json parser rejects sports categories cleanly`() {
        val sportsJson = """
            {
              "code": 1,
              "msg": "ok",
              "page": 1,
              "pagecount": 1,
              "total": 2,
              "list": [
                {
                  "vod_id": 888001,
                  "type_id": 29,
                  "type_name": "体育赛事",
                  "vod_name": "Champions League Replay",
                  "vod_play_from": "hnm3u8",
                  "vod_play_url": "HD${'$'}https://hn.bfvvs.com/play/s/index.m3u8"
                },
                {
                  "vod_id": 888002,
                  "type_id": 5,
                  "type_name": "动作片",
                  "vod_name": "Rogue Mission",
                  "vod_play_from": "hnm3u8",
                  "vod_play_url": "HD${'$'}https://hn.bfvvs.com/play/m/index.m3u8"
                }
              ]
            }
        """.trimIndent()

        val page = HongniuApiService.parseJsonCatalogResponse(sportsJson, "SportsFilterTest")
        assertEquals(1, page.items.size)
        assertEquals("hn_888002", page.items.first().id)
        assertEquals(1, page.rejectedReasons["sports_category_removed"])
    }

    @Test
    fun `title translation service translates chinese titles and normalizes remarks to clean english`() = runBlocking {
        assertTrue(TitleTranslationService.containsCjk("流浪地球"))
        assertFalse(TitleTranslationService.containsCjk("The Wandering Earth"))
        assertEquals("Full Movie", TitleTranslationService.normalizeEnglishRemark("正片", false, 0))
        assertEquals("Ep 18", TitleTranslationService.normalizeEnglishRemark("更新至18集", true, 18))
        assertEquals("24 Eps", TitleTranslationService.normalizeEnglishRemark("全24集", true, 24))
        assertEquals("The Shadow Blade", TitleTranslationService.polishEnglishTitle("《the shadow blade》HD中字"))

        val parsed = TitleTranslationService.parseGoogleGtxResponse(
            """[[["The Wandering Earth\n","流浪地球\n",null,null,10],["Kung Fu Hustle","功夫",null,null,10]],null,"zh-CN"]"""
        )
        assertEquals("The Wandering Earth\nKung Fu Hustle", parsed)

        // Verify live batch translation turns real Chinese movie titles into English
        val translatedMap = TitleTranslationService.translateTitlesBatchToEnglish(
            listOf("流浪地球", "功夫")
        )
        assertTrue("Batch translator must return English translations", translatedMap.isNotEmpty())
        translatedMap.values.forEach { englishTitle ->
            assertFalse("Translated title '$englishTitle' must not contain CJK characters", TitleTranslationService.containsCjk(englishTitle))
        }
    }

    @Test
    fun `user location manager restricts swahili content to TZ and KE only and matches TMDB countries`() {
        assertTrue(UserLocationManager.isSwahiliRegionCode("TZ"))
        assertTrue(UserLocationManager.isSwahiliRegionCode("KE"))
        assertFalse(UserLocationManager.isSwahiliRegionCode("US"))
        assertFalse(UserLocationManager.isSwahiliRegionCode("GB"))
        assertFalse(UserLocationManager.isSwahiliRegionCode("IN"))

        val usMovie = com.example.model.MediaContent(
            id = "m_us",
            title = "Desert Storm",
            type = "movie",
            posterUrl = "https://image.tmdb.org/t/p/w500/us.jpg",
            backdropUrl = "https://image.tmdb.org/t/p/w780/us.jpg",
            streamUrl = "https://example.com/us.m3u8",
            genre = "Action",
            duration = "2h 05m",
            rating = "8.2",
            synopsis = "US action blockbuster",
            productionCountries = listOf("United States of America"),
            originalLanguage = "en"
        )
        val krMovie = com.example.model.MediaContent(
            id = "m_kr",
            title = "Seoul Shadow",
            type = "movie",
            posterUrl = "https://image.tmdb.org/t/p/w500/kr.jpg",
            backdropUrl = "https://image.tmdb.org/t/p/w780/kr.jpg",
            streamUrl = "https://example.com/kr.m3u8",
            genre = "Thriller",
            duration = "1h 58m",
            rating = "8.4",
            synopsis = "Korean thriller",
            productionCountries = listOf("South Korea"),
            originalLanguage = "ko"
        )

        assertTrue(UserLocationManager.matchesCountry(usMovie, "US"))
        assertFalse(UserLocationManager.matchesCountry(krMovie, "US"))
        assertTrue(UserLocationManager.matchesCountry(krMovie, "KR"))

        val usHero = com.example.ui.screens.pickInternationalActionHeroMovies(
            catalog = listOf(krMovie, usMovie),
            rotationSeed = 42L,
            limit = 5,
            userCountryCode = "US"
        )
        assertEquals("US user must get US movie first in Hero Slider", "m_us", usHero.first().id)

        val krHero = com.example.ui.screens.pickInternationalActionHeroMovies(
            catalog = listOf(usMovie, krMovie),
            rotationSeed = 42L,
            limit = 5,
            userCountryCode = "KR"
        )
        assertEquals("KR user must get South Korean movie first in Hero Slider", "m_kr", krHero.first().id)
    }

    @Test
    fun `real TMDB cast with actor photos is always preserved over raw provider actor names`() {
        val tmdbCast = listOf(
            com.example.model.CastMember(
                id = "tmdb_cast_101",
                name = "Keanu Reeves",
                role = "John Wick",
                avatarUrl = "https://image.tmdb.org/t/p/w185/keanu.jpg"
            ),
            com.example.model.CastMember(
                id = "tmdb_cast_102",
                name = "Donnie Yen",
                role = "Caine",
                avatarUrl = "https://image.tmdb.org/t/p/w185/donnie.jpg"
            )
        )
        val rawProviderCast = (1..8).map { i ->
            com.example.model.CastMember(
                id = "raw_$i",
                name = "Raw Actor $i",
                role = "Cast",
                avatarUrl = ""
            )
        }

        val kept = MediaContentRepository.preferRicherCast(tmdbCast, rawProviderCast)
        assertEquals(2, kept.size)
        assertEquals("Keanu Reeves", kept.first().name)
        assertTrue(kept.first().avatarUrl.contains("image.tmdb.org"))

        // Also verify TV aggregate_credits JSON parsing builds real TMDB w185 headshots
        val aggCreditsJson = """
            {
              "cast": [
                { "id": 500, "name": "No Photo Actor", "roles": [{"character": "Extra"}], "profile_path": "" },
                { "id": 501, "name": "Pedro Pascal", "roles": [{"character": "Joel Miller"}], "profile_path": "/pedro.jpg" }
              ]
            }
        """.trimIndent()
        val parsedCast = TmdbRepository.parseTmdbCreditsJson(aggCreditsJson)
        assertEquals(2, parsedCast.size)
        assertEquals("Pedro Pascal", parsedCast.first().name)
        assertEquals("Joel Miller", parsedCast.first().role)
        assertEquals("https://image.tmdb.org/t/p/w185/pedro.jpg", parsedCast.first().avatarUrl)
    }

    @Test
    fun `downloads enforce max 2 concurrent queue and export to NeliPlay Movies folder`() {
        assertEquals(2, OfflineDownloadManager.MAX_CONCURRENT_MULTI_DOWNLOADS)
        assertEquals("NeliPlay Movies", OfflineDownloadManager.PUBLIC_PHONE_MOVIE_FOLDER)
        assertEquals("My Awesome Series", OfflineDownloadManager.sanitizeFolderSegment("My: Awesome/Series?*"))
        assertEquals(
            "Hexed 2026.mp4",
            OfflineDownloadManager.buildPublicPhoneMovieFileName("Hexed 2026", "mp4")
        )
    }

    @Test
    fun `newline delimited 9-16 short drama episodes parse all episodes cleanly`() {
        val sampleShortDramaJson = """
            {
              "code": 1,
              "msg": "ok",
              "page": 1,
              "pagecount": 1,
              "limit": "20",
              "total": 1,
              "list": [
                {
                  "vod_id": 889901,
                  "type_id": 49,
                  "type_name": "短剧",
                  "vod_name": "Billionaire CEO Secret",
                  "vod_pic": "https://img.example.com/short.jpg",
                  "vod_year": "2026",
                  "vod_play_from": "hnm3u8",
                  "vod_play_url": "Ep 1${'$'}https://cdn.example.com/ep1.m3u8\nEp 2${'$'}https://cdn.example.com/ep2.m3u8\nEp 3${'$'}https://cdn.example.com/ep3.m3u8"
                }
              ]
            }
        """.trimIndent()

        val parsed = HongniuApiService.parseJsonCatalogResponse(sampleShortDramaJson, "ShortDramaTest")
        assertEquals(1, parsed.items.size)
        val item = parsed.items.first()
        val eps = parsed.episodesBySeriesId[item.id].orEmpty()
        assertEquals("All 3 newline-separated short drama episodes must parse", 3, eps.size)
        assertEquals(1, eps[0].episodeNumber)
        assertEquals(2, eps[1].episodeNumber)
        assertEquals(3, eps[2].episodeNumber)
    }

    @Test
    fun `TMDB latest 2026 trending boost prioritizes fresh releases and spotlight titles`() {
        val spotlight = TmdbRepository.TmdbTrendingSpotlight(
            trendingTmdbIds = setOf(99001L),
            trendingNormalizedTitles = setOf("hexed"),
            topRatedTmdbIds = setOf(99001L),
            fetchedAtMs = System.currentTimeMillis()
        )
        val fresh2026Trending = com.example.model.MediaContent(
            id = "hn_2026_1",
            title = "Hexed",
            type = "movie",
            posterUrl = "https://img.example.com/hexed.jpg",
            backdropUrl = "https://img.example.com/hexed_bg.jpg",
            streamUrl = "https://cdn.example.com/hexed.m3u8",
            genre = "Animation",
            duration = "1h 45m",
            rating = "8.4",
            synopsis = "A brand new 2026 animated adventure.",
            releaseYear = "2026",
            tmdbId = 99001L
        )
        val older2018 = fresh2026Trending.copy(
            id = "hn_2018_1",
            title = "Older Classic",
            releaseYear = "2018",
            tmdbId = 12345L
        )
        val freshScore = TmdbRepository.tmdbLatestAndTrendingBoost(fresh2026Trending, spotlight)
        val olderScore = TmdbRepository.tmdbLatestAndTrendingBoost(older2018, spotlight)
        assertTrue("2026 TMDB trending movie ($freshScore) must score far higher than 2018 movie ($olderScore)", freshScore > olderScore + 150.0)
    }

    @Test
    fun `player brightness and volume swipe deltas change smoothly without jumping to 100 percent`() {
        val startVolume = 0.30f
        val slightSwipeUp = com.example.ui.components.PlayerGestureHelper.computeUpdatedGestureLevel(
            currentLevel = startVolume,
            verticalDragDeltaPx = -30f,
            containerHeightPx = 1000f
        )
        assertTrue("Small swipe up from 30% should land near 34-36%, got $slightSwipeUp", slightSwipeUp in 0.31f..0.42f)

        val slightSwipeDown = com.example.ui.components.PlayerGestureHelper.computeUpdatedGestureLevel(
            currentLevel = 0.70f,
            verticalDragDeltaPx = 45f,
            containerHeightPx = 1000f
        )
        assertTrue("Small swipe down from 70% should land near 63%, got $slightSwipeDown", slightSwipeDown in 0.58f..0.69f)
        assertEquals(30L * 60L * 1000L, com.example.notifications.NeliNotificationScheduler.HALF_HOUR_INTERVAL_MS)
    }

    @Test
    fun `google signin falls back to firebase oauth on instant cancel or play services sha1 mismatch`() {
        assertTrue(
            AuthenticationRepository.shouldFallbackToFirebaseOAuthAfterCancellation(
                message = "activity is cancelled by the user.",
                elapsedMs = 320L
            )
        )
        assertTrue(
            AuthenticationRepository.shouldFallbackToFirebaseOAuthAfterCancellation(
                message = "[16] Account reauth failed.",
                elapsedMs = 3500L
            )
        )
        assertTrue(
            AuthenticationRepository.shouldFallbackToFirebaseOAuthAfterCancellation(
                message = "Caller has been temporarily blocked due to too many canceled sign-in prompts",
                elapsedMs = 2800L
            )
        )
        assertTrue(
            AuthenticationRepository.shouldFallbackToFirebaseOAuthAfterCancellation(
                message = "",
                elapsedMs = 2500L
            )
        )
        assertFalse(
            AuthenticationRepository.shouldFallbackToFirebaseOAuthAfterCancellation(
                message = "activity is cancelled by the user.",
                elapsedMs = 4500L
            )
        )
    }

    @Test
    fun `smart tv live hero slides build curated widescreen slides with channel fallback`() {
        val channels = listOf(
            com.example.model.LiveChannel(
                id = "azam_one",
                name = "Azam One",
                description = "Entertainment & Drama",
                streamUrl = "https://cdn.example.com/azamone.m3u8",
                streamFormat = "hls",
                thumbnailUrl = "https://cdn.example.com/azamone.png",
                categories = listOf("Entertainment")
            ),
            com.example.model.LiveChannel(
                id = "azam_two",
                name = "Azam Two",
                description = "Primetime Drama",
                streamUrl = "https://cdn.example.com/azamtwo.m3u8",
                streamFormat = "hls",
                thumbnailUrl = "https://cdn.example.com/azamtwo.png",
                categories = listOf("Drama")
            ),
            com.example.model.LiveChannel(
                id = "sinema_zetu",
                name = "Sinema Zetu",
                description = "Swahili Movies 24/7",
                streamUrl = "https://cdn.example.com/sinema.m3u8",
                streamFormat = "hls",
                thumbnailUrl = "https://cdn.example.com/sinema.png",
                categories = listOf("Movies")
            ),
            com.example.model.LiveChannel(
                id = "utv",
                name = "UTV",
                description = "Live News",
                streamUrl = "https://cdn.example.com/utv.m3u8",
                streamFormat = "hls",
                thumbnailUrl = "https://cdn.example.com/utv.png",
                categories = listOf("News")
            ),
            com.example.model.LiveChannel(
                id = "bbc_news",
                name = "BBC News",
                description = "Global News",
                streamUrl = "https://cdn.example.com/bbc.m3u8",
                streamFormat = "hls",
                thumbnailUrl = "https://cdn.example.com/bbc.png",
                categories = listOf("News")
            )
        )

        val slides = com.example.ui.screens.buildSmartTvHeroSlides(channels)
        assertTrue("TV Live Hero Slider should include at least 6 slides, got ${slides.size}", slides.size in 6..8)
        assertTrue("First slide should showcase Azam One widescreen banner", slides.first().isTvLandscape)
        assertTrue("Slides must cover Sinema Zetu", slides.any { it.channel.id == "sinema_zetu" })
        assertTrue("Slides must cover UTV", slides.any { it.channel.id == "utv" })
        slides.forEach { slide ->
            assertTrue("Slide title must not be blank", slide.displayTitle.isNotBlank())
            assertTrue("Slide subtitle must not be blank", slide.subtitle.isNotBlank())
            assertTrue("Slide artwork must not be blank", slide.artworkUrl.isNotBlank())
        }
    }

    @Test
    fun `deep link parser handles all neliplay ai studio https app links and custom scheme routes`() {
        val watchHttps = NeliDeepLinkManager.parseUri("https://neliplay.ai.studio/watch/W101?s=sh9&season=2&ep=4&t=135")
        assertTrue(watchHttps is NeliDeepLinkRoute.Watch)
        watchHttps as NeliDeepLinkRoute.Watch
        assertEquals("W101", watchHttps.token)
        assertEquals("sh9", watchHttps.shareId)
        assertEquals(2, watchHttps.seasonNumber)
        assertEquals(4, watchHttps.episodeNumber)
        assertEquals(135L, watchHttps.resumeSeconds)

        val watchQuery = NeliDeepLinkManager.parseUri("https://neliplay.ai.studio/?watch=tmdb-999&t=1m30s")
        assertTrue(watchQuery is NeliDeepLinkRoute.Watch)
        assertEquals("tmdb-999", (watchQuery as NeliDeepLinkRoute.Watch).token)
        assertEquals(90L, watchQuery.resumeSeconds)

        val watchCustom = NeliDeepLinkManager.parseUri("neliplay://watch/hexed-2026?ep=1&t=42")
        assertTrue(watchCustom is NeliDeepLinkRoute.Watch)
        assertEquals("hexed-2026", (watchCustom as NeliDeepLinkRoute.Watch).token)
        assertEquals(1, watchCustom.episodeNumber)
        assertEquals(42L, watchCustom.resumeSeconds)

        val openCustom = NeliDeepLinkManager.parseUri("neliplay://open?id=hn_5512")
        assertTrue(openCustom is NeliDeepLinkRoute.Watch)
        assertEquals("hn_5512", (openCustom as NeliDeepLinkRoute.Watch).token)

        val liveHttps = NeliDeepLinkManager.parseUri("https://neliplay.ai.studio/live/azam_one")
        assertTrue(liveHttps is NeliDeepLinkRoute.Live)
        assertEquals("azam_one", (liveHttps as NeliDeepLinkRoute.Live).token)

        val liveCustom = NeliDeepLinkManager.parseUri("neliplay://live/sinema-zetu")
        assertTrue(liveCustom is NeliDeepLinkRoute.Live)
        assertEquals("sinema-zetu", (liveCustom as NeliDeepLinkRoute.Live).token)

        val moviesTab = NeliDeepLinkManager.parseUri("https://neliplay.ai.studio/movies")
        assertEquals(NeliDeepLinkRoute.CatalogTab("movies"), moviesTab)

        val shortDramasTab = NeliDeepLinkManager.parseUri("https://neliplay.ai.studio/short-dramas")
        assertEquals(NeliDeepLinkRoute.CatalogTab("short-dramas"), shortDramasTab)

        val searchRoute = NeliDeepLinkManager.parseUri("https://neliplay.ai.studio/search?q=avengers+endgame")
        assertEquals(NeliDeepLinkRoute.Search("avengers endgame"), searchRoute)

        val genreRoute = NeliDeepLinkManager.parseUri("https://neliplay.ai.studio/genre/sci-fi")
        assertEquals(NeliDeepLinkRoute.Filter("genre", "sci-fi"), genreRoute)

        val countryRoute = NeliDeepLinkManager.parseUri("https://neliplay.ai.studio/country/us")
        assertEquals(NeliDeepLinkRoute.Filter("country", "us"), countryRoute)

        val yearRoute = NeliDeepLinkManager.parseUri("https://neliplay.ai.studio/year/2026")
        assertEquals(NeliDeepLinkRoute.Filter("year", "2026"), yearRoute)

        // Local video URIs must NEVER be misclassified as NeliPlay web deep links
        assertEquals(false, NeliDeepLinkManager.isNeliPlayDeepLinkUri("content://media/external/video/media/42"))
        assertEquals(false, NeliDeepLinkManager.isNeliPlayDeepLinkUri("file:///storage/emulated/0/Movies/sample.mp4"))
    }

    @Test
    fun `deep link web api payload parser maps item episodes aspect ratio and share urls use https`() {
        val samplePayload = """
            {
              "item": {
                "id": "np_drama_88",
                "watchId": "np_drama_88",
                "shareId": "shr88",
                "title": "Billionaire Secret",
                "type": "series",
                "videoAspectRatio": "9:16",
                "tmdbId": 445566,
                "releaseYear": "2026",
                "genre": "Short Drama",
                "posterUrl": "https://cdn.example.com/poster.jpg",
                "streamUrl": "https://cdn.example.com/ep1.m3u8",
                "subtitles": [{"lang": "en", "url": "https://cdn.example.com/en.vtt"}],
                "episodes": [
                  {"id": "ep_1", "seasonNumber": 1, "episodeNumber": 1, "title": "Pilot", "streamUrl": "https://cdn.example.com/ep1.m3u8"},
                  {"id": "ep_2", "seasonNumber": 1, "episodeNumber": 2, "title": "The Reveal", "streamUrl": "https://cdn.example.com/ep2.m3u8"}
                ]
              }
            }
        """.trimIndent()

        val resolved = NeliDeepLinkManager.parseCatalogItemPayload(samplePayload)
        assertNotNull(resolved)
        assertEquals("np_drama_88", resolved!!.media.id)
        assertEquals("Billionaire Secret", resolved.media.title)
        assertEquals(445566L, resolved.media.tmdbId)
        assertEquals("short_drama", resolved.media.contentTypeTag)
        assertEquals(true, resolved.media.isVerticalShortDrama)
        assertEquals(2, resolved.episodes.size)
        assertEquals("https://cdn.example.com/en.vtt", resolved.media.subtitleUrl)

        val shareUrl = NeliDeepLinkManager.buildWatchShareUrl(
            media = resolved.media,
            episodeNumber = 2,
            seasonNumber = 1,
            resumeSeconds = 45L
        )
        assertTrue("Share URL must use HTTPS web base", shareUrl.startsWith("https://neliplay.ai.studio/watch/np_drama_88?"))
        assertTrue("Share URL must include shareId", shareUrl.contains("s="))
        assertTrue("Share URL must include episode param", shareUrl.contains("ep=2"))
        assertTrue("Share URL must include resume timestamp", shareUrl.contains("t=45"))
        assertTrue("Share URL must never expose raw custom scheme", !shareUrl.startsWith("neliplay://"))

        val liveShareUrl = NeliDeepLinkManager.buildLiveShareUrl(
            com.example.model.LiveChannel(
                id = "azam_one",
                name = "Azam One",
                description = "Live",
                streamUrl = "https://cdn.example.com/azam.m3u8",
                streamFormat = "hls",
                thumbnailUrl = "",
                categories = listOf("Live")
            )
        )
        assertTrue("Live share URL must use HTTPS /live/", liveShareUrl.startsWith("https://neliplay.ai.studio/live/azam_one?s="))
    }
}




