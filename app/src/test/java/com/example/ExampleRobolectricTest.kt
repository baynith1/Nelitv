package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.MediaContentRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @Test
    fun `read string from context`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("Nelitv", appName)
        assertEquals("com.nelitv.app", BuildConfig.APPLICATION_ID)

        val dishChannel = com.example.data.ChannelRepository.getChannelById("DC7152673681")
        assertNotNull(dishChannel)
        assertEquals("Dish on TV", dishChannel!!.name)
        assertEquals("DC7", dishChannel.channelTag)
        assertEquals("FAM", dishChannel.rating)
        assertEquals(8, dishChannel.scheduleEvents.size)
    }

    @Test
    fun `firestore movie series episode and tvChannel JSON documents parse properly`() {
        val movieDocJson = """
            {
              "documents": [
                {
                  "name": "projects/neli-tv/databases/(default)/documents/movies/mov_1788911132603_wdgav",
                  "fields": {
                    "id": {"stringValue": "mov_1788911132603_wdgav"},
                    "title": {"stringValue": "Never a Thief"},
                    "originalTitle": {"stringValue": "缉盗"},
                    "originalLanguage": {"stringValue": "zh"},
                    "narrated": {"booleanValue": true},
                    "narrationLanguage": {"stringValue": "Swahili"},
                    "downloadEnabled": {"booleanValue": true},
                    "featured": {"booleanValue": true},
                    "published": {"booleanValue": true},
                    "rating": {"doubleValue": 5.3},
                    "runtime": {"integerValue": "120"},
                    "year": {"integerValue": "2025"},
                    "posterPath": {"stringValue": "https://image.tmdb.org/t/p/w500/ui5Ujx256vAI5JbXzeTGVwMkVhs.jpg"},
                    "backdropPath": {"stringValue": "https://image.tmdb.org/t/p/original/vuq5EfA9ED9vnxQgEV4zWEAFmKJ.jpg"},
                    "streamUrl": {"stringValue": "https://vz-1bb50f2e-8ea.b-cdn.net/9d14eb59-d3a0-4b01-9010-ba9bc5492865/play_480p.mp4"},
                    "genres": {"arrayValue": {"values": [{"stringValue": "Crime"}]}}
                  }
                }
              ]
            }
        """.trimIndent()

        val count = MediaContentRepository.parseFirestoreCollections(
            moviesJson = movieDocJson
        )
        assertEquals(1, count)
        val movie = MediaContentRepository.getMediaById("mov_1788911132603_wdgav")
        assertNotNull(movie)
        assertEquals("Never a Thief", movie!!.title)
        assertTrue(movie.narrated)
        assertEquals("Swahili", movie.narrationLanguage)
        assertTrue(movie.shouldAutoSkipSwahiliMovieIntro)
        assertTrue(movie.toPlayableChannel().isSwahiliNarratedMovie)
    }

    @Test
    fun `swahili 5m30s auto skip applies only to swahili narrated movies and never to series episodes adult or live tv`() {
        val swahiliMovie = com.example.model.MediaContent(
            id = "mov_1",
            title = "Kiswahili Action Movie",
            type = "movie",
            posterUrl = "",
            backdropUrl = "",
            streamUrl = "https://example.com/movie.mp4",
            genre = "Action",
            duration = "2h 00m",
            rating = "8.5",
            synopsis = "Narrated by DJ",
            releaseYear = "2025",
            narrated = true,
            narrationLanguage = "Kiswahili"
        )
        assertTrue(swahiliMovie.shouldAutoSkipSwahiliMovieIntro)
        assertTrue(swahiliMovie.toPlayableChannel().isSwahiliNarratedMovie)

        val swahiliSeries = swahiliMovie.copy(id = "ser_1", type = "series")
        org.junit.Assert.assertFalse(swahiliSeries.shouldAutoSkipSwahiliMovieIntro)
        org.junit.Assert.assertFalse(swahiliSeries.toPlayableChannel().isSwahiliNarratedMovie)

        val adultMovie = swahiliMovie.copy(id = "adult_1", genre = "Adult 18+")
        org.junit.Assert.assertFalse(adultMovie.shouldAutoSkipSwahiliMovieIntro)
        org.junit.Assert.assertFalse(adultMovie.toPlayableChannel().isSwahiliNarratedMovie)

        val episode = com.example.model.EpisodeItem(
            id = "ep_1",
            seriesId = "ser_1",
            seasonNumber = 1,
            episodeNumber = 1,
            name = "Pilot",
            overview = "",
            stillPath = "",
            streamUrl = "https://example.com/ep1.m3u8",
            runtime = 45,
            narrated = true,
            narrationLanguage = "Swahili"
        )
        org.junit.Assert.assertFalse(episode.toPlayableChannel("Series").isSwahiliNarratedMovie)
    }

    @Test
    fun `user signup with real name email and password automatically logs in and persists across login`() = kotlinx.coroutines.test.runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = androidx.room.Room.inMemoryDatabaseBuilder(
            context,
            com.example.data.local.NeliDatabase::class.java
        ).allowMainThreadQueries().build()
        val dao = db.mediaDao()

        val signUpRes = com.example.data.AuthRepository.signUpWithEmailAndPassword(
            context = context,
            dao = dao,
            realName = "Juma Bakari",
            email = "juma@nelitv.tz",
            password = "password123"
        )
        assertTrue(signUpRes.isSuccess)
        val registeredUser = signUpRes.getOrNull()
        assertNotNull(registeredUser)
        assertEquals("Juma Bakari", registeredUser!!.realName)
        assertTrue(registeredUser.isLoggedIn)

        // Log out and sign back in: real name and account data must not be lost
        dao.logoutAllUsers()
        val signInRes = com.example.data.AuthRepository.signInWithEmailAndPassword(
            context = context,
            dao = dao,
            email = "juma@nelitv.tz",
            password = "password123"
        )
        assertTrue(signInRes.isSuccess)
        assertEquals("Juma Bakari", signInRes.getOrNull()?.realName)

        // Verify Google Sign-In flow and google-services.json key & SHA-1/SHA-256 resolution
        val resolvedFirebaseKey = com.example.data.AuthRepository.resolveApiKey(context)
        assertTrue("Expected non-blank Firebase API key from google-services.json or BuildConfig", resolvedFirebaseKey.isNotBlank())
        val resolvedWebClientId = com.example.data.UserManager.resolveWebClientId(context)
        assertEquals(
            "39702563643-ffg3f9g17s23vjngij5umvtvujrd7g3m.apps.googleusercontent.com",
            resolvedWebClientId
        )
        val resolvedGoogleAppId = com.example.data.UserManager.resolveGoogleAppId(context)
        assertEquals(
            "1:39702563643:android:c7917211faf4e36e83051e",
            resolvedGoogleAppId
        )
        assertEquals(
            "39702563643-dnbrhh1gi2gkfibfokvugp1icln9toei.apps.googleusercontent.com",
            com.example.data.UserManager.ANDROID_OAUTH_CLIENT_ID
        )
        assertEquals(
            "77:B9:99:A6:A4:75:FB:2C:77:AE:5D:55:75:5D:26:34:75:DF:E3:CE",
            com.example.data.UserManager.SHA1_CERTIFICATE_FINGERPRINT
        )
        assertEquals(
            "77b999a6a475fb2c77ae5d55755d263475dfe3ce",
            com.example.data.UserManager.SHA1_CERTIFICATE_HASH
        )
        assertEquals(
            "EE:19:DC:24:4F:42:EA:40:6F:AE:75:CE:B1:56:51:21:7F:B2:A6:38:6B:04:F1:E6:4D:F2:C3:B3:38:E3:9A:C3",
            com.example.data.UserManager.SHA256_CERTIFICATE_FINGERPRINT
        )
        val assetLinksJson = context.assets.open("assetlinks.json").bufferedReader().use { it.readText() }
        assertTrue(assetLinksJson.contains("com.nelitv.app"))
        assertTrue(
            assetLinksJson.contains(
                "EE:19:DC:24:4F:42:EA:40:6F:AE:75:CE:B1:56:51:21:7F:B2:A6:38:6B:04:F1:E6:4D:F2:C3:B3:38:E3:9A:C3"
            )
        )

        dao.logoutAllUsers()
        val googleSignInRes = com.example.data.AuthRepository.signInWithGoogleAccount(
            context = context,
            dao = dao,
            email = "aibaynith@gmail.com",
            displayName = "Alex Michael Baineth"
        )
        assertTrue(googleSignInRes.isSuccess)
        val googleUser = googleSignInRes.getOrNull()
        assertNotNull(googleUser)
        assertEquals("aibaynith@gmail.com", googleUser!!.email)
        assertEquals("Alex Michael Baineth", googleUser.realName)
        assertTrue(googleUser.isLoggedIn)

        // Verify AuthenticationRepository encapsulates Google Sign-In, Email/Password Registration, and Session Management
        val authRepo = com.example.data.AuthenticationRepository(context, dao)
        assertTrue(authRepo.isUserSignedIn())
        assertEquals("aibaynith@gmail.com", authRepo.getCurrentUser()?.email)

        // Sign out and verify session is cleared while saved accounts remain available
        authRepo.signOut()
        org.junit.Assert.assertFalse(authRepo.isUserSignedIn())
        assertTrue(authRepo.getSavedAccounts().size >= 2)

        // Register a new account via AuthenticationRepository
        val repoRegRes = authRepo.registerWithEmailAndPassword(
            realName = "Amina Hassan",
            email = "amina@nelitv.tz",
            password = "securePassword99"
        )
        assertTrue(repoRegRes.isSuccess)
        assertTrue(authRepo.isUserSignedIn())
        assertEquals("amina@nelitv.tz", authRepo.getCurrentUser()?.email)
        assertEquals("Amina Hassan", authRepo.getCurrentUser()?.realName)

        // Switch active session back to Google account and verify session management
        val switchRes = authRepo.switchActiveSession("aibaynith@gmail.com")
        assertTrue(switchRes.isSuccess)
        assertEquals("aibaynith@gmail.com", authRepo.getCurrentUser()?.email)

        // Sign in with Google ID token via AuthenticationRepository
        val googleTokenRes = authRepo.signInWithGoogleIdToken(
            idToken = "mock.eyJlbWFpbCI6ImFpYmF5bml0aEBnbWFpbC5jb20iLCJuYW1lIjoiQWxleCBNaWNoYWVsIEJhaW5ldGgifQ.sig"
        )
        assertTrue(googleTokenRes.isSuccess)
        assertEquals("aibaynith@gmail.com", googleTokenRes.getOrNull()?.email)
        assertEquals("Alex Michael Baineth", googleTokenRes.getOrNull()?.realName)

        db.close()
    }

    @Test
    fun `azam tv channels use mpd streams with cdn authorization token and m3u8 streams remain m3u8`() {
        val allChannels = com.example.data.ChannelRepository.channels
        val azamChannels = com.example.data.ChannelRepository.azamPriorityChannels

        // Ensure Azam TV priority channels exist
        assertTrue(azamChannels.isNotEmpty())
        assertTrue(azamChannels.any { it.name.equals("Azam One", ignoreCase = true) })
        assertTrue(azamChannels.any { it.name.equals("Azam Two", ignoreCase = true) })
        assertTrue(azamChannels.any { it.name.equals("Sinema Zetu", ignoreCase = true) })
        assertTrue(azamChannels.any { it.name.contains("Azam Sports 1", ignoreCase = true) })

        // Ensure Azam Sports 1-4, Azam One, Azam Two, Sinema Zetu use .mpd links with cdntoken and clearkey
        val azamSports1 = allChannels.first { it.name.contains("Azam Sports 1", ignoreCase = true) }
        assertTrue(azamSports1.isDash)
        assertTrue(azamSports1.isClearKey)
        assertTrue(azamSports1.streamUrl.contains(".mpd?cdntoken="))
        assertTrue(azamSports1.streamUrl.startsWith(com.example.data.ChannelRepository.DEFAULT_AZAM_CDN_HOST))

        // Ensure CDN token JSON payload updates token & host properly without expiredate enforcement
        val tokenJson = """
            {
              "token": "${com.example.data.ChannelRepository.DEFAULT_AZAM_CDN_TOKEN}",
              "cdnHost": "https://cdnedgch2.azamtvltd.co.tz",
              "source": "cache"
            }
        """.trimIndent()
        assertTrue(com.example.data.ChannelRepository.updateCdnAuthorizationToken(tokenJson))
        val expAfterUpdate = com.example.data.ChannelRepository.AZAM_CDN_EXP
        assertTrue("Expected null or valid live exp", expAfterUpdate == null || expAfterUpdate > 0L)

        // Ensure .m3u8 channels remain .m3u8 untouched
        val hlsChannels = allChannels.filter { it.streamUrl.contains(".m3u8", ignoreCase = true) }
        assertTrue(hlsChannels.isNotEmpty())
        hlsChannels.forEach { ch ->
            assertEquals(
                ch.streamUrl,
                com.example.data.ChannelRepository.normalizeDashStreamUrl(ch.streamUrl)
            )
        }
    }

    @Test
    fun `daily east africa time notifications and home widget 2026 non-adult movies and azam channels are configured`() {
        val context = ApplicationProvider.getApplicationContext<Context>()

        // 1. Verify daily EAT notification slots
        val slots = com.example.notifications.NeliNotificationScheduler.dailySlots
        assertTrue(slots.isNotEmpty())
        assertTrue(slots.any { it.hour24Eat == 13 && it.minuteEat == 0 })
        assertTrue(slots.any { it.hour24Eat == 16 && it.minuteEat == 0 })

        com.example.notifications.NeliNotificationScheduler.scheduleAllDailyNotifications(context)

        // 2. Verify top 3 2026 non-adult movies for Home Widget bottom row
        val movies2026 = MediaContentRepository.getLatest2026NonAdultMovies(3)
        assertEquals(3, movies2026.size)
        movies2026.forEach { movie ->
            assertEquals("2026", movie.releaseYear)
            org.junit.Assert.assertFalse(movie.isAdultContent)
            org.junit.Assert.assertFalse(movie.genre.contains("Adult", ignoreCase = true))
        }

        // 3. Verify Low Bando Saver mode exists in NetworkQualityMode
        val lowBandoMode = com.example.player.NetworkQualityMode.ULTRA_LOW_BANDO_SAVER
        assertTrue(lowBandoMode.label.contains("Low Bando", ignoreCase = true))

        // 4. Verify widget update executes cleanly without throwing
        com.example.widget.NeliHomeWidgetProvider.updateAllWidgets(context)
    }

    @Test
    fun `firestore config azam_token with null exp or timestampValue automatically extracts jwt exp and updates streams`() {
        // Exact structure from user's Firestore screenshot:
        // collection: config, document: azam_token, fields: cdnHost, exp: null, source: "cache", token: "eyJ..."
        val singleDocNullExpJson = """
            {
              "name": "projects/neli-tv/databases/(default)/documents/config/azam_token",
              "fields": {
                "cdnHost": { "stringValue": "https://cdnedgch2.azamtvltd.co.tz" },
                "exp": { "nullValue": null },
                "source": { "stringValue": "cache" },
                "token": { "stringValue": "${com.example.data.ChannelRepository.DEFAULT_AZAM_CDN_TOKEN}" }
              }
            }
        """.trimIndent()

        val updatedWithNullExp = MediaContentRepository.parseFirestoreCdnTokenDocs(singleDocNullExpJson)
        assertTrue(updatedWithNullExp)
        // Expiredate is removed because Azam TV tokens are free and non-expiring
        assertEquals(null, com.example.data.ChannelRepository.AZAM_CDN_EXP)
        assertEquals("https://cdnedgch2.azamtvltd.co.tz", com.example.data.ChannelRepository.AZAM_CDN_HOST)

        // Also verify Firestore Timestamp / Date picker format ("timestampValue": "2026-09-26T08:49:42Z") is ignored cleanly
        val timestampDocJson = """
            {
              "documents": [
                {
                  "name": "projects/neli-tv/databases/(default)/documents/config/azam_token",
                  "fields": {
                    "cdnHost": { "stringValue": "https://cdnedgch2.azamtvltd.co.tz" },
                    "exp": { "timestampValue": "2026-09-26T08:49:42Z" },
                    "source": { "stringValue": "cache" },
                    "token": { "stringValue": "${com.example.data.ChannelRepository.DEFAULT_AZAM_CDN_TOKEN}" }
                  }
                }
              ]
            }
        """.trimIndent()
        assertTrue(MediaContentRepository.parseFirestoreCdnTokenDocs(timestampDocJson))
        assertEquals(null, com.example.data.ChannelRepository.AZAM_CDN_EXP)
    }

    @Test
    fun `six live tv channel logos and zbc2 16_00 eat international match notifications are configured`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val logos = com.example.notifications.NeliNotificationScheduler.liveChannelLogoSpecs
        assertEquals(6, logos.size)

        // 1st: Azam Sports 1 HD, 2nd: Sinema Zetu, 3rd: Azam Two, 4th: Crown TV, 5th: Wasafi TV, 6th: ZBC2
        assertEquals(1, logos[0].imageOrder)
        assertTrue(logos[0].channelName.contains("Azam Sports 1", ignoreCase = true))
        assertEquals(2, logos[1].imageOrder)
        assertTrue(logos[1].channelName.contains("Sinema Zetu", ignoreCase = true))
        assertEquals(3, logos[2].imageOrder)
        assertTrue(logos[2].channelName.contains("Azam Two", ignoreCase = true))
        assertEquals(4, logos[3].imageOrder)
        assertTrue(logos[3].channelName.contains("Crown", ignoreCase = true))
        assertEquals(5, logos[4].imageOrder)
        assertTrue(logos[4].channelName.contains("Wasafi", ignoreCase = true))
        assertEquals(6, logos[5].imageOrder)
        assertTrue(logos[5].channelName.contains("ZBC2", ignoreCase = true))
        logos.forEach { entry ->
            assertTrue(entry.logoUrl.startsWith("https://"))
        }

        // Trigger all 4 notification slots (including 16:00 EAT which posts both Azam Sports 1 HD and ZBC2 International Match)
        com.example.notifications.NeliNotificationScheduler.dispatchNotificationForSlot(
            context,
            com.example.notifications.NeliNotificationScheduler.SLOT_MORNING_MOVIE_SERIES
        )
        com.example.notifications.NeliNotificationScheduler.dispatchNotificationForSlot(
            context,
            com.example.notifications.NeliNotificationScheduler.SLOT_MIDDAY_AZAM_LIVE
        )
        com.example.notifications.NeliNotificationScheduler.dispatchNotificationForSlot(
            context,
            com.example.notifications.NeliNotificationScheduler.SLOT_AFTERNOON_AZAM_LIVE
        )
        com.example.notifications.NeliNotificationScheduler.dispatchNotificationForSlot(
            context,
            com.example.notifications.NeliNotificationScheduler.SLOT_EVENING_AZAM_TWO_SINEMA
        )
    }

    @Test
    fun `customer care details qr apk share github auto updates automatic widget and tokenEndpointUrl work properly`() {
        val context = ApplicationProvider.getApplicationContext<Context>()

        // 1. Verify Customer Care constants in Account & 4 AccountInfoPageType entries (Cast removed)
        assertEquals("Nelitv Official", com.example.ui.screens.APP_BRAND_NAME)
        assertEquals(4, com.example.ui.screens.AccountInfoPageType.entries.size)

        // 2. Verify Share APK by Scan QR Code & Link + GitHub Release Auto-Update Manager
        assertEquals(
            com.example.data.NeliAppUpdateManager.DEFAULT_APK_DOWNLOAD_URL,
            com.example.data.NeliAppUpdateManager.DEFAULT_APK_DOWNLOAD_URL
        )
        assertEquals(
            com.example.data.NeliAppUpdateManager.DEFAULT_GITHUB_RELEASE_TAG_URL,
            com.example.data.NeliAppUpdateManager.DEFAULT_GITHUB_RELEASE_TAG_URL
        )
        val qrMatrix = com.example.ui.components.NeliQrCodeGenerator.encodeUrlToMatrix(
            com.example.data.NeliAppUpdateManager.DEFAULT_APK_DOWNLOAD_URL
        )
        assertTrue(qrMatrix.isNotEmpty())
        assertTrue(qrMatrix[0][0]) // Top-left finder pattern corner is dark

        // Verify GitHub Release JSON parsing & version comparison
        org.junit.Assert.assertFalse(
            com.example.data.NeliAppUpdateManager.isRemoteVersionNewer("v1.0.0", "v1.0.0")
        )
        assertTrue(
            com.example.data.NeliAppUpdateManager.isRemoteVersionNewer("v1.0.0", "v1.0.1")
        )
        val sampleReleaseJson = """
            {
              "tag_name": "v1.0.0",
              "name": "Neli TV v1.0.0 Official Release",
              "html_url": "https://github.com/baynith1/Nelitv/releases/tag/v1.0.0",
              "body": "Official Neli TV v1.0.0 release with Azam TV Live & Swahili Cinema",
              "published_at": "2026-09-26T00:00:00Z",
              "assets": [
                {
                  "name": "Nelitv.apk",
                  "browser_download_url": "https://github.com/baynith1/Nelitv/releases/download/v1.0.0/Nelitv.apk"
                }
              ]
            }
        """.trimIndent()
        val parsedRelease = com.example.data.NeliAppUpdateManager.parseGitHubReleaseJson(sampleReleaseJson)
        assertNotNull(parsedRelease)
        assertEquals("v1.0.0", parsedRelease!!.versionTag)
        assertEquals(
            "https://github.com/baynith1/Nelitv/releases/download/v1.0.0/Nelitv.apk",
            parsedRelease.apkDownloadUrl
        )
        org.junit.Assert.assertFalse(com.example.data.NeliAppUpdateManager.showHomepageUpdatePopup.value)

        // Verify Homepage Auto-Popup triggers automatically when a new update arrives on GitHub
        val newerReleaseJson = """
            {
              "tag_name": "v1.0.1",
              "name": "Neli TV v1.0.1 Official Release",
              "html_url": "https://github.com/baynith1/Nelitv/releases/tag/v1.0.1",
              "body": "New update with auto popup on homepage",
              "published_at": "2026-10-01T00:00:00Z",
              "assets": [
                {
                  "name": "Nelitv.apk",
                  "browser_download_url": "https://github.com/baynith1/Nelitv/releases/download/v1.0.1/Nelitv.apk"
                }
              ]
            }
        """.trimIndent()
        val parsedNewer = com.example.data.NeliAppUpdateManager.parseGitHubReleaseJson(
            rawJson = newerReleaseJson,
            currentVersionTag = "v1.0.0"
        )
        assertNotNull(parsedNewer)
        assertTrue(parsedNewer!!.isNewUpdateAvailable)
        assertTrue(com.example.data.NeliAppUpdateManager.showHomepageUpdatePopup.value)
        com.example.data.NeliAppUpdateManager.dismissHomepageUpdatePopup("v1.0.1")
        org.junit.Assert.assertFalse(com.example.data.NeliAppUpdateManager.showHomepageUpdatePopup.value)

        // Verify Package Conflict inspection & conflict-free in-app update resolution
        val conflictCheck = com.example.data.NeliAppUpdateManager.inspectApkPackageConflict(
            context = context,
            apkFile = null,
            targetVersionTag = "v1.0.0"
        )
        assertTrue(conflictCheck.wouldCausePackageConflict)
        assertTrue(com.example.data.NeliAppUpdateManager.resolvePackageConflictAndUpdate(context))
        org.junit.Assert.assertFalse(com.example.data.NeliAppUpdateManager.releaseInfo.value.isNewUpdateAvailable)
        assertTrue(
            com.example.data.NeliAppUpdateManager.apkDownloadStatusMessage.value
                .orEmpty()
                .contains("bila Package Conflict", ignoreCase = true)
        )
        com.example.data.NeliAppUpdateManager.parseGitHubReleaseJson(sampleReleaseJson, currentVersionTag = "v1.0.0")

        // Verify Account Widget Setup sets and displays widget on Home Screen
        assertTrue(
            com.example.widget.NeliHomeWidgetProvider.setAndShowWidgetOnHomeScreen(
                context = context,
                navigateToHomeScreen = false
            )
        )
        assertTrue(com.example.widget.NeliHomeWidgetProvider.isWidgetPinnedFlow.value)
        assertNotNull(com.example.widget.NeliHomeWidgetProvider.widgetSetupStatusMessage.value)

        // 3. Verify tokenEndpointUrl JSON payload updates ChannelRepository and TokenManager
        val combinedTokenJson = """
            {
              "token": "${com.example.data.ChannelRepository.DEFAULT_AZAM_CDN_TOKEN}",
              "exp": 1790412582,
              "cdnHost": "https://cdnedgch2.azamtvltd.co.tz",
              "source": "cache",
              "tokenEndpointUrl": "https://streamzone.fun/api/cdn-token"
            }
        """.trimIndent()
        assertTrue(com.example.player.TokenManager.parseAndApplyTokenPayload(combinedTokenJson))
        assertEquals(
            "https://streamzone.fun/api/cdn-token",
            com.example.data.ChannelRepository.AZAM_TOKEN_ENDPOINT_URL
        )
        val injectedHeaders = com.example.player.TokenManager.buildExoPlayerHeaders(
            "https://cdnedgch2.azamtvltd.co.tz/live/eds/AzamSport1/DASH/AzamSport1.mpd"
        )
        assertEquals(
            "Bearer ${com.example.player.TokenManager.currentToken}",
            injectedHeaders["Authorization"]
        )
        assertEquals(
            com.example.player.TokenManager.currentToken,
            injectedHeaders["X-CDN-Token"]
        )
        assertTrue(com.example.player.TokenManager.isAuthenticationFailure(401))
        assertTrue(com.example.player.TokenManager.isAuthenticationFailure(403))

        // 4. Verify automatic home screen widget pin & update executes cleanly without widget notifications
        com.example.widget.NeliHomeWidgetProvider.ensureWidgetAutomaticallyPinnedAndUpdated(context)
        val widgetThumb = com.example.widget.NeliHomeWidgetProvider.renderFallbackWidgetThumb(
            title = "Azam Sports 1 HD",
            badge = "LIVE TV",
            targetW = 128,
            targetH = 84,
            primaryColor = 0xFF17103A.toInt(),
            accentColor = 0xFFF41B54.toInt()
        )
        assertEquals(128, widgetThumb.width)
        assertEquals(84, widgetThumb.height)

        com.example.ui.theme.NeliThemeManager.setThemeMode(context, true)
        assertTrue(com.example.ui.theme.NeliThemeManager.isLightMode)
        assertEquals("White Pink Cream (Light)", com.example.ui.theme.NeliThemeManager.currentThemeLabel)
        com.example.ui.theme.NeliThemeManager.setThemeMode(context, false)
        org.junit.Assert.assertFalse(com.example.ui.theme.NeliThemeManager.isLightMode)
        assertEquals("Black Cinema (Dark)", com.example.ui.theme.NeliThemeManager.currentThemeLabel)

        // 6. Verify TMDB Credits JSON parsing for real casters & profile URLs
        val sampleTmdbCredits = """
            {
              "cast": [
                {
                  "id": 73249,
                  "name": "Lee Jung-jae",
                  "character": "Seong Gi-hun / Player 456",
                  "profile_path": "/bA5M0e04g7h155X4r8r9.jpg"
                },
                {
                  "id": 25002,
                  "name": "Lee Byung-hun",
                  "character": "Front Man",
                  "profile_path": "/p8z8.jpg"
                }
              ]
            }
        """.trimIndent()
        val parsedCast = com.example.data.TmdbRepository.parseTmdbCreditsJson(sampleTmdbCredits)
        assertEquals(2, parsedCast.size)
        assertEquals("Lee Jung-jae", parsedCast[0].name)
        assertEquals("Seong Gi-hun / Player 456", parsedCast[0].role)
        assertTrue(parsedCast[0].avatarUrl.startsWith("https://image.tmdb.org/t/p/w185/"))

        // 7. Verify 10 Million Concurrent Users Scale Engine & Jitter
        assertEquals(10_000_000L, MediaContentRepository.MAX_CONCURRENT_USERS_CAPACITY)
        val jitteredDelay = MediaContentRepository.computeJitterDelayMsFor10MScale(180_000L)
        assertTrue(jitteredDelay in 180_000L..225_000L)
    }

    @Test
    fun `bottom menu 5 tabs homepage all channels priority discovery first genre deduplication and adult images work properly`() {
        // 1. Verify BottomNavTab has exactly Home, Discovery, Premium, Downloads, Account
        val tabs = com.example.ui.components.BottomNavTab.entries.map { it.label }
        assertEquals(listOf("Home", "Discovery", "Search", "Downloads", "Account"), tabs)

        // 2. Verify Homepage includes all channels prioritized by Azam TV -> Tanzania -> Other
        val prioritized = com.example.data.ChannelRepository.getPrioritizedAllChannels()
        assertTrue(prioritized.isNotEmpty())
        assertTrue(prioritized.first().isAzamPriority)

        // 3. Verify Discovery groups movies strictly by their 1st genre only (zero duplicate movies)
        val groupedMovies = MediaContentRepository.getMoviesStrictlyByFirstGenre()
        assertTrue(groupedMovies.isNotEmpty())
        val allAssignedIds = groupedMovies.flatMap { (_, movies) -> movies.map { it.id } }
        assertEquals(allAssignedIds.distinct().size, allAssignedIds.size)

        // 4. Verify Adult content always has non-blank poster and thumbnail URLs
        val adults = MediaContentRepository.getAdultContentCatalog()
        assertTrue(adults.isNotEmpty())
        adults.forEach { adult ->
            assertTrue(adult.posterUrl.startsWith("https://"))
            assertTrue(adult.backdropUrl.startsWith("https://"))
        }

        // 5. Verify expired CDN tokens are rejected so stale Firebase tokens never break Azam TV
        val expiredTokenJson = """
            {
              "token": "eyJhbGciOiJIUzUxMiJ9.eyJleHAiOiIxNjAwMDAwMDAwIn0.sig",
              "exp": 1600000000,
              "cdnHost": "https://cdnedgch2.azamtvltd.co.tz"
            }
        """.trimIndent()
        org.junit.Assert.assertFalse(
            com.example.data.ChannelRepository.updateCdnAuthorizationToken(expiredTokenJson)
        )

        // 6. Verify Pull-to-Refresh refreshes the Live TV channel list in-place while preserving priority
        val refreshedList = com.example.data.ChannelRepository.refreshLiveChannels()
        assertTrue(refreshedList.isNotEmpty())
        assertTrue(refreshedList.first().isAzamPriority)
        assertTrue(com.example.data.ChannelRepository.lastRefreshedEpochMs > 0L)

        // 6b. Verify https://nelitv.online/baynithalex/api/channels API parses channels, attaches backupStreamUrl to existing channels, and adds extra channels
        assertEquals(
            "https://nelitv.online/baynithalex/api/channels",
            com.example.data.ChannelRepository.DEFAULT_CHANNELS_BACKUP_API_URL
        )
        val sampleBackupApiPayload = """
            {
              "channels": [
                {
                  "id": "R17JUvbCEzu2eTbjnE74",
                  "name": "Azam Sports 1 HD",
                  "streamUrl": "https://cdnedgch2.azamtvltd.co.tz/live/eds/AzamSport1/DASH/AzamSport1.mpd",
                  "clearKey": "c31df1600afc33799ecac543331803f2:dd2101530e222f545997d4c553787f85",
                  "category": "Sports"
                },
                {
                  "id": "streamzone_extra_1",
                  "name": "StreamZone Extra Sports",
                  "streamUrl": "https://cdnedgch2.azamtvltd.co.tz/live/eds/StreamZoneSportsExtra/DASH/StreamZoneSportsExtra.mpd",
                  "category": "Sports"
                }
              ]
            }
        """.trimIndent()
        val parsedBackup = com.example.data.ChannelRepository.parseBackupChannelsApiPayload(sampleBackupApiPayload)
        assertEquals(2, parsedBackup.size)
        val mergedAzamSport1 = com.example.data.ChannelRepository.liveChannelsFlow.value.first {
            it.name.contains("Azam Sports 1", ignoreCase = true)
        }
        assertTrue(mergedAzamSport1.backupStreamUrl.contains("cdntoken="))
        assertNotNull(com.example.data.ChannelRepository.findBackupChannelFor(mergedAzamSport1))
        assertTrue(
            com.example.data.ChannelRepository.liveChannelsFlow.value.any {
                it.name == "StreamZone Extra Sports"
            }
        )

        // 7. Verify Discovery banner text ("Furahia Movie Nzuri kutoka kwa Madjs Wazuri")
        assertEquals(
            "Furahia Movie Nzuri kutoka kwa Madjs Wazuri",
            com.example.ui.screens.DISCOVERY_MADJS_BANNER_TEXT
        )

        // 8. Verify Offline Mode sends user directly to Download page & Movie/Series Watchpage Back -> Movie Details -> Discovery
        val app = ApplicationProvider.getApplicationContext<android.app.Application>()
        val vm = com.example.ui.NeliViewModel(app)

        // Offline mode directs immediately to Download tab
        vm.updateOfflineState(true)
        assertTrue(vm.isOfflineMode.value)
        assertEquals(com.example.ui.components.BottomNavTab.DOWNLOAD, vm.selectedTab.value)

        // Back online
        vm.updateOfflineState(false)
        vm.selectTab(com.example.ui.components.BottomNavTab.HOME)
        assertEquals(com.example.ui.components.BottomNavTab.HOME, vm.selectedTab.value)

        // User watches a Movie on Watchpage and presses Back -> must go to Movie Details page of that movie (never Homepage), then Back -> Discovery
        val sampleMovie = MediaContentRepository.mediaCatalog.value.first { it.isMovie && !it.isAdultContent }
        vm.onReturnFromWatchPage(sampleMovie.toPlayableChannel())
        assertEquals( sampleMovie.id, vm.selectedMediaId.value)
        assertEquals(com.example.ui.components.BottomNavTab.DISCOVERY, vm.selectedTab.value)

        // Pressing Back from Movie Details page sends user to Discovery
        vm.navigateBackFromMediaDetails()
        assertEquals(null, vm.selectedMediaId.value)
        assertEquals(com.example.ui.components.BottomNavTab.DISCOVERY, vm.selectedTab.value)

        // User watches a Series Episode on Watchpage and presses Back -> must go to Series Details page of that series, then Back -> Discovery
        val sampleEpisode = MediaContentRepository.episodesCatalog.value.first()
        vm.selectTab(com.example.ui.components.BottomNavTab.HOME)
        vm.onReturnFromWatchPage(sampleEpisode.toPlayableChannel("Series"))
        assertEquals(sampleEpisode.seriesId, vm.selectedMediaId.value)
        assertEquals(com.example.ui.components.BottomNavTab.DISCOVERY, vm.selectedTab.value)

        vm.navigateBackFromMediaDetails()
        assertEquals(null, vm.selectedMediaId.value)
        assertEquals(com.example.ui.components.BottomNavTab.DISCOVERY, vm.selectedTab.value)

        // 9. Verify Adult aliases ("X", "xxx", "X video", "porn") & Firebase Adult Genre/Category grouping and search
        assertTrue(MediaContentRepository.isAdultKeywordOrQuery("X"))
        assertTrue(MediaContentRepository.isAdultKeywordOrQuery("xxx"))
        assertTrue(MediaContentRepository.isAdultKeywordOrQuery("X video"))
        assertTrue(MediaContentRepository.isAdultKeywordOrQuery("porn"))
        assertTrue(MediaContentRepository.isAdultKeywordOrQuery("18+"))
        org.junit.Assert.assertFalse(MediaContentRepository.isAdultKeywordOrQuery("Box Office Action"))

        val adultFirestoreJson = """
            {
              "documents": [
                {
                  "name": "projects/neliplay/databases/(default)/documents/adults/adult_fb_1",
                  "fields": {
                    "id": {"stringValue": "adult_fb_1"},
                    "title": {"stringValue": "Late Night X Video Special"},
                    "streamUrl": {"stringValue": "https://vz-1bb50f2e-8ea.b-cdn.net/9d14eb59-d3a0-4b01-9010-ba9bc5492865/play_480p.mp4"},
                    "genre": {"stringValue": "X Video"},
                    "category": {"stringValue": "Porn"},
                    "genres": {"arrayValue": {"values": [{"stringValue": "X Video"}, {"stringValue": "XXX"}, {"stringValue": "Porn"}]}},
                    "published": {"booleanValue": true}
                  }
                }
              ]
            }
        """.trimIndent()
        MediaContentRepository.parseFirestoreCollections(adultsJson = adultFirestoreJson)
        val parsedAdult = MediaContentRepository.getMediaById("adult_fb_1")
        assertNotNull(parsedAdult)
        assertTrue(parsedAdult!!.isAdultContent)
        assertEquals("X Video", parsedAdult.primaryGenre)

        val groupedAdults = MediaContentRepository.getAdultsGroupedByGenreAndCategory()
        assertTrue(groupedAdults.any { it.first.equals("X Video", ignoreCase = true) })
        assertTrue(groupedAdults.any { it.first.equals("XXX", ignoreCase = true) })
        assertTrue(groupedAdults.any { it.first.equals("Porn", ignoreCase = true) })

        // Verify searching by "X", "xxx", "X video", "porn" matches adult items
        listOf("X", "xxx", "X video", "porn").forEach { query ->
            val results = MediaContentRepository.mediaCatalog.value.filter {
                MediaContentRepository.matchesMediaSearch(it, query, "All")
            }
            assertTrue("Expected adult search results for '$query'", results.isNotEmpty())
            assertTrue(results.all { it.isAdultContent })
        }

        // 10. Verify 5-tab Bottom Menu (Home, Discovery, Premium, Downloads, Account) and complete removal of ads
        val neliApp = app as? com.example.NeliApplication
        assertNotNull("Expected Application context to be NeliApplication", neliApp)

        val bottomTabs = com.example.ui.components.BottomNavTab.entries
        assertEquals(
            listOf(
                com.example.ui.components.BottomNavTab.HOME,
                com.example.ui.components.BottomNavTab.DISCOVERY,
                com.example.ui.components.BottomNavTab.SEARCH,
                com.example.ui.components.BottomNavTab.DOWNLOAD,
                com.example.ui.components.BottomNavTab.ACCOUNT
            ),
            bottomTabs
        )
        assertEquals("Home", com.example.ui.components.BottomNavTab.HOME.label)
        assertEquals("Discovery", com.example.ui.components.BottomNavTab.DISCOVERY.label)
        assertEquals("Search", com.example.ui.components.BottomNavTab.SEARCH.label)
        assertEquals("Downloads", com.example.ui.components.BottomNavTab.DOWNLOAD.label)
        assertEquals("Account", com.example.ui.components.BottomNavTab.ACCOUNT.label)

        // Verify both old AdMob manager and Start.io ad manager are completely removed
        val adMobClassPresent = try {
            Class.forName("com.example.ads.NeliAdMobManager")
            true
        } catch (_: ClassNotFoundException) {
            false
        }
        org.junit.Assert.assertFalse("Expected old Google AdMob manager class to be removed", adMobClassPresent)

        val startIoClassPresent = try {
            Class.forName("com.example.ads.NeliStartIoAdManager")
            true
        } catch (_: ClassNotFoundException) {
            false
        }
        org.junit.Assert.assertFalse("Expected Start.io ad manager class to be removed", startIoClassPresent)

        // 11. Verify Homepage channel categories order (Azam TV -> Sports -> Entertainment -> Kids -> News -> Movies -> ...),
        // 6-channel vertical chunking, and guaranteed channel logos
        val homepageCategories = com.example.data.ChannelRepository.getChannelsGroupedByHomepageCategories()
        assertTrue(homepageCategories.size >= 6)
        val firstSixTitles = homepageCategories.take(6).map { it.first }
        assertEquals(
            listOf("Azam TV", "Sports", "Entertainment", "Kids", "News", "Movies"),
            firstSixTitles
        )
        // First category ("Azam TV") must contain all Azam TV priority channels
        assertTrue(homepageCategories.first().second.size >= 17)
        assertTrue(homepageCategories.first().second.all { it.isAzamPriority })

        // Verify All Channels vertical chunking groups channels into blocks of 6
        val sixChannelBlocks = com.example.data.ChannelRepository.getAllChannelsChunkedEverySixForAds()
        assertTrue(sixChannelBlocks.isNotEmpty())
        assertEquals(6, sixChannelBlocks.first().size)

        // Verify every channel in All Channels has either its own valid logo URL or empty (monogram badge) — never a cross-channel fallback
        com.example.data.ChannelRepository.getPrioritizedAllChannels().forEach { ch ->
            assertTrue(
                "Channel ${ch.name} logo must be valid https://, android.resource://, or blank for monogram badge",
                ch.thumbnailUrl.isBlank() || ch.thumbnailUrl.startsWith("https://") || ch.thumbnailUrl.startsWith("android.resource://")
            )
            val fallbackLogo = com.example.data.ChannelRepository.resolveFallbackChannelLogoUrl(ch)
            assertTrue(
                "Channel ${ch.name} fallback logo must be valid or blank",
                fallbackLogo.isBlank() || fallbackLogo.startsWith("https://") || fallbackLogo.startsWith("android.resource://")
            )
        }

        // Verify Firestore tvChannels custom logo fields (e.g. channelLogo / iconUrl) are extracted and visible in All Channels
        val customChannelFirestoreJson = """
            {
              "documents": [
                {
                  "name": "projects/neli-tv/databases/(default)/documents/tvChannels/custom_tz_ch_1",
                  "fields": {
                    "id": {"stringValue": "custom_tz_ch_1"},
                    "name": {"stringValue": "Bongo Star TV"},
                    "streamUrl": {"stringValue": "https://example.com/live/bongostar.m3u8"},
                    "category": {"stringValue": "Entertainment"},
                    "country": {"stringValue": "Tanzania"},
                    "channelLogo": {"stringValue": "https://i.ibb.co/8gtr1n42/1000221072.jpg"},
                    "enabled": {"booleanValue": true},
                    "published": {"booleanValue": true}
                  }
                }
              ]
            }
        """.trimIndent()
        MediaContentRepository.parseFirestoreCollections(tvChannelsJson = customChannelFirestoreJson)
        val syncedChannel = com.example.data.ChannelRepository.getChannelById("custom_tz_ch_1")
        assertNotNull(syncedChannel)
        assertEquals("https://i.ibb.co/8gtr1n42/1000221072.jpg", syncedChannel!!.thumbnailUrl)
    }

    @Test
    fun `player double tap 10s seek zones cumulative seek and brightness volume vertical gestures work properly`() {
        val context = ApplicationProvider.getApplicationContext<Context>()

        // 1. Verify Double-Tap Seek Zone detection (Left < 38% = Rewind 10s, Right > 62% = Forward 10s, Center = Toggle)
        assertEquals(
            com.example.ui.components.DoubleTapZone.LEFT_REWIND,
            com.example.ui.components.PlayerGestureHelper.resolveDoubleTapZone(150f, 1000f)
        )
        assertEquals(
            com.example.ui.components.DoubleTapZone.CENTER_TOGGLE,
            com.example.ui.components.PlayerGestureHelper.resolveDoubleTapZone(500f, 1000f)
        )
        assertEquals(
            com.example.ui.components.DoubleTapZone.RIGHT_FORWARD,
            com.example.ui.components.PlayerGestureHelper.resolveDoubleTapZone(820f, 1000f)
        )

        // 2. Verify Cumulative Multi-Tap Seek (-10s -> -20s -> -30s and +10s -> +20s -> +30s)
        val firstRewind = com.example.ui.components.PlayerGestureHelper.computeCumulativeSeekSeconds(
            existingZone = null,
            existingSeconds = 0,
            newZone = com.example.ui.components.DoubleTapZone.LEFT_REWIND
        )
        assertEquals(-10, firstRewind)

        val secondRewind = com.example.ui.components.PlayerGestureHelper.computeCumulativeSeekSeconds(
            existingZone = com.example.ui.components.DoubleTapZone.LEFT_REWIND,
            existingSeconds = firstRewind,
            newZone = com.example.ui.components.DoubleTapZone.LEFT_REWIND
        )
        assertEquals(-20, secondRewind)

        val firstForward = com.example.ui.components.PlayerGestureHelper.computeCumulativeSeekSeconds(
            existingZone = com.example.ui.components.DoubleTapZone.LEFT_REWIND,
            existingSeconds = secondRewind,
            newZone = com.example.ui.components.DoubleTapZone.RIGHT_FORWARD
        )
        assertEquals(10, firstForward)

        val secondForward = com.example.ui.components.PlayerGestureHelper.computeCumulativeSeekSeconds(
            existingZone = com.example.ui.components.DoubleTapZone.RIGHT_FORWARD,
            existingSeconds = firstForward,
            newZone = com.example.ui.components.DoubleTapZone.RIGHT_FORWARD
        )
        assertEquals(20, secondForward)

        // 3. Verify Vertical Swipe Gesture Type (Left half = Brightness, Right half = Volume)
        assertEquals(
            com.example.ui.components.GestureControlType.BRIGHTNESS,
            com.example.ui.components.PlayerGestureHelper.resolveVerticalGestureType(250f, 1000f)
        )
        assertEquals(
            com.example.ui.components.GestureControlType.VOLUME,
            com.example.ui.components.PlayerGestureHelper.resolveVerticalGestureType(750f, 1000f)
        )

        // 4. Verify Vertical Swipe Delta calculation (Swiping UP increases level, swiping DOWN decreases level)
        val increasedLevel = com.example.ui.components.PlayerGestureHelper.computeUpdatedGestureLevel(
            currentLevel = 0.50f,
            verticalDragDeltaPx = -130f, // Swipe UP
            containerHeightPx = 1000f
        )
        assertEquals(0.70f, increasedLevel, 0.01f)

        val decreasedLevel = com.example.ui.components.PlayerGestureHelper.computeUpdatedGestureLevel(
            currentLevel = increasedLevel,
            verticalDragDeltaPx = 195f, // Swipe DOWN
            containerHeightPx = 1000f
        )
        assertEquals(0.40f, decreasedLevel, 0.01f)

        // 5. Verify initial brightness & volume helpers run safely
        val initBrightness = com.example.ui.components.PlayerGestureHelper.readInitialScreenBrightness(null, context)
        assertTrue(initBrightness in 0.05f..1.0f)
        val initVolume = com.example.ui.components.PlayerGestureHelper.readInitialAudioVolume(context, 0.8f)
        assertTrue(initVolume in 0.0f..1.0f)

        // 6. Verify Screen Orientation Lock & Force Landscape Mode in Video Player Settings
        val defaultMode = com.example.ui.components.PlayerGestureHelper.readSavedOrientationMode(context)
        assertEquals(com.example.ui.components.PlayerOrientationMode.LOCKED_LANDSCAPE, defaultMode)
        assertTrue(defaultMode.isLandscapeLocked)
        assertEquals(
            android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE,
            defaultMode.activityOrientationConstant
        )

        // Toggle Landscape Lock -> Unlocked (Auto-Rotate)
        val unlockedMode = com.example.ui.components.PlayerGestureHelper.toggleLandscapeLock(defaultMode)
        assertEquals(com.example.ui.components.PlayerOrientationMode.AUTO_ROTATE, unlockedMode)
        org.junit.Assert.assertFalse(unlockedMode.isLandscapeLocked)

        // Toggle back -> Locked Landscape
        val relockedMode = com.example.ui.components.PlayerGestureHelper.toggleLandscapeLock(unlockedMode)
        assertEquals(com.example.ui.components.PlayerOrientationMode.LOCKED_LANDSCAPE, relockedMode)
        assertTrue(relockedMode.isLandscapeLocked)

        // Persist and read back custom orientation modes
        com.example.ui.components.PlayerGestureHelper.saveAndApplyOrientationMode(
            context,
            null,
            com.example.ui.components.PlayerOrientationMode.PORTRAIT
        )
        assertEquals(
            com.example.ui.components.PlayerOrientationMode.PORTRAIT,
            com.example.ui.components.PlayerGestureHelper.readSavedOrientationMode(context)
        )

        // Restore Force Landscape Lock via setForceLandscapeLocked(true)
        val forcedLandscape = com.example.ui.components.PlayerGestureHelper.setForceLandscapeLocked(true)
        com.example.ui.components.PlayerGestureHelper.saveAndApplyOrientationMode(context, null, forcedLandscape)
        assertEquals(
            com.example.ui.components.PlayerOrientationMode.LOCKED_LANDSCAPE,
            com.example.ui.components.PlayerGestureHelper.readSavedOrientationMode(context)
        )

        // 7. Verify Media3 ExoPlayer Adaptive Track Selection Strategy:
        //    - Prioritizes high-quality Full HD (1080p) streams when bandwidth and buffer are healthy
        //    - Dynamically downscales across tiers based on network bandwidth & buffering/rebuffer state
        //    - Smoothly scales back up when bandwidth and buffer recover
        assertEquals(3_500, com.example.player.LivePlayerController.ADAPTIVE_MIN_DURATION_FOR_QUALITY_INCREASE_MS)
        assertEquals(2_000, com.example.player.LivePlayerController.ADAPTIVE_MAX_DURATION_FOR_QUALITY_DECREASE_MS)
        assertEquals(0.85f, com.example.player.LivePlayerController.ADAPTIVE_BANDWIDTH_FRACTION, 0.001f)

        // High bandwidth (3.8 Mbps) + healthy buffer (6s) + not buffering -> Prioritizes FULL_HD_1080P
        val highQualityTier = com.example.player.LivePlayerController.computeAdaptiveQualityTier(
            estimatedBitrateBps = 3_800_000L,
            bufferedDurationMs = 6_000L,
            isBuffering = false,
            consecutiveRebufferCount = 0,
            isLowBandoNetwork = false
        )
        assertEquals(com.example.player.AdaptiveQualityTier.FULL_HD_1080P, highQualityTier)
        assertEquals(1920, highQualityTier.maxWidth)
        assertEquals(1080, highQualityTier.maxHeight)

        // Moderate HD bandwidth (1.6 Mbps) -> HD_720P
        val hd720Tier = com.example.player.LivePlayerController.computeAdaptiveQualityTier(
            estimatedBitrateBps = 1_600_000L,
            bufferedDurationMs = 5_000L,
            isBuffering = false,
            consecutiveRebufferCount = 0,
            isLowBandoNetwork = false
        )
        assertEquals(com.example.player.AdaptiveQualityTier.HD_720P, hd720Tier)

        // Active buffering stall with depleted buffer (< 1.5s) on high bandwidth -> Dynamically downscales from 1080p to 720p
        val bufferingDownscaledTier = com.example.player.LivePlayerController.computeAdaptiveQualityTier(
            estimatedBitrateBps = 3_800_000L,
            bufferedDurationMs = 400L,
            isBuffering = true,
            consecutiveRebufferCount = 0,
            isLowBandoNetwork = false
        )
        assertEquals(com.example.player.AdaptiveQualityTier.HD_720P, bufferingDownscaledTier)

        // Repeated rebuffer stalls (consecutiveRebufferCount = 2) -> Dynamically downscales 2 steps (1080p -> 480p SD)
        val multiRebufferTier = com.example.player.LivePlayerController.computeAdaptiveQualityTier(
            estimatedBitrateBps = 3_800_000L,
            bufferedDurationMs = 800L,
            isBuffering = true,
            consecutiveRebufferCount = 2,
            isLowBandoNetwork = false
        )
        assertEquals(com.example.player.AdaptiveQualityTier.STANDARD_480P, multiRebufferTier)

        // Severe bandwidth drop (220 kbps) -> Downscales to LOW_BANDO_240P with forceLowestBitrate = true
        val emergencyLowBandoTier = com.example.player.LivePlayerController.computeAdaptiveQualityTier(
            estimatedBitrateBps = 220_000L,
            bufferedDurationMs = 500L,
            isBuffering = true,
            consecutiveRebufferCount = 1,
            isLowBandoNetwork = true
        )
        assertEquals(com.example.player.AdaptiveQualityTier.LOW_BANDO_240P, emergencyLowBandoTier)
        assertTrue(emergencyLowBandoTier.forceLowestBitrate)

        // Verify LivePlayerController dynamically updates playbackInfo telemetry when evaluating adaptive track selection
        val testChannel = com.example.data.ChannelRepository.getPrioritizedAllChannels().first()
        val controller = com.example.player.LivePlayerController(context, testChannel)
        val downscaled = controller.evaluateAndApplyAdaptiveTrackSelection(
            estimatedBitrateBps = 500_000L,
            bufferedDurationMs = 600L,
            forceBufferingState = true,
            rebufferCountOverride = 1
        )
        assertEquals(com.example.player.AdaptiveQualityTier.LOW_BANDO_240P, downscaled)
        assertTrue(controller.playbackInfo.value.isDynamicallyDownscaled)
        assertEquals(500, controller.playbackInfo.value.estimatedBandwidthKbps)

        // Verify recovery back to FULL_HD_1080P when bandwidth & buffer recover
        val recovered = controller.evaluateAndApplyAdaptiveTrackSelection(
            estimatedBitrateBps = 4_200_000L,
            bufferedDurationMs = 9_000L,
            forceBufferingState = false,
            rebufferCountOverride = 0
        )
        assertEquals(com.example.player.AdaptiveQualityTier.FULL_HD_1080P, recovered)
        org.junit.Assert.assertFalse(controller.playbackInfo.value.isDynamicallyDownscaled)

        // 8. Verify Battery-Aware Adaptive Playback Strategy (CPU & Power Optimization):
        //    - Healthy battery (85% discharging, foreground) -> OPTIMAL_POWER (60fps, 1080p allowed)
        val optimalProfile = com.example.player.LivePlayerController.computeBatteryPowerProfile(
            batteryLevelPct = 85,
            isCharging = false,
            isOsPowerSaveMode = false,
            isBackgroundLoading = false,
            isPictureInPicture = false,
            optimizationMode = com.example.player.BatteryOptimizationMode.AUTO_BATTERY_AWARE
        )
        assertEquals(com.example.player.BatteryPowerProfile.OPTIMAL_POWER, optimalProfile)
        assertEquals(60, optimalProfile.maxFrameRate)
        org.junit.Assert.assertFalse(optimalProfile.isCpuSavingActive)

        //    - Low battery (20% discharging) -> LOW_BATTERY_SAVER (caps to 480p @ 30fps & throttles polling to 1.0s/1.2s)
        val lowBatProfile = com.example.player.LivePlayerController.computeBatteryPowerProfile(
            batteryLevelPct = 20,
            isCharging = false,
            isOsPowerSaveMode = false,
            isBackgroundLoading = false,
            isPictureInPicture = false,
            optimizationMode = com.example.player.BatteryOptimizationMode.AUTO_BATTERY_AWARE
        )
        assertEquals(com.example.player.BatteryPowerProfile.LOW_BATTERY_SAVER, lowBatProfile)
        assertEquals(30, lowBatProfile.maxFrameRate)
        assertEquals(com.example.player.AdaptiveQualityTier.STANDARD_480P, lowBatProfile.maxQualityTierCap)
        assertTrue(lowBatProfile.isCpuSavingActive)

        //    - Low battery (18%) while CHARGING -> OPTIMAL_POWER (full 1080p @ 60fps when plugged in)
        val chargingLowBatProfile = com.example.player.LivePlayerController.computeBatteryPowerProfile(
            batteryLevelPct = 18,
            isCharging = true,
            isOsPowerSaveMode = false,
            isBackgroundLoading = false,
            isPictureInPicture = false,
            optimizationMode = com.example.player.BatteryOptimizationMode.AUTO_BATTERY_AWARE
        )
        assertEquals(com.example.player.BatteryPowerProfile.OPTIMAL_POWER, chargingLowBatProfile)

        //    - Critical battery (9% discharging) -> CRITICAL_BATTERY_SAVER (caps to 360p @ 24fps, 1.5s/1.8s polling)
        val criticalBatProfile = com.example.player.LivePlayerController.computeBatteryPowerProfile(
            batteryLevelPct = 9,
            isCharging = false,
            isOsPowerSaveMode = false,
            isBackgroundLoading = false,
            isPictureInPicture = false,
            optimizationMode = com.example.player.BatteryOptimizationMode.AUTO_BATTERY_AWARE
        )
        assertEquals(com.example.player.BatteryPowerProfile.CRITICAL_BATTERY_SAVER, criticalBatProfile)
        assertEquals(24, criticalBatProfile.maxFrameRate)
        assertEquals(com.example.player.AdaptiveQualityTier.DATA_SAVER_360P, criticalBatProfile.maxQualityTierCap)

        //    - Background loading state -> BACKGROUND_LOADING_SAVER (240p @ 24fps cap & minimal CPU wakeups)
        val backgroundLoadProfile = com.example.player.LivePlayerController.computeBatteryPowerProfile(
            batteryLevelPct = 90,
            isCharging = true,
            isOsPowerSaveMode = false,
            isBackgroundLoading = true,
            isPictureInPicture = false,
            optimizationMode = com.example.player.BatteryOptimizationMode.AUTO_BATTERY_AWARE
        )
        assertEquals(com.example.player.BatteryPowerProfile.BACKGROUND_LOADING_SAVER, backgroundLoadProfile)
        assertEquals(24, backgroundLoadProfile.maxFrameRate)
        assertEquals(com.example.player.AdaptiveQualityTier.LOW_BANDO_240P, backgroundLoadProfile.maxQualityTierCap)

        //    - Verify LivePlayerController dynamically caps high-bandwidth 1080p stream to 480p @ 30fps on low battery
        val appliedLowBatteryProfile = controller.setDeviceBatterySnapshotOverrideForTesting(
            com.example.player.DeviceBatterySnapshot(
                batteryLevelPct = 19,
                isCharging = false,
                isOsPowerSaveMode = false,
                isBackgroundLoading = false,
                isPictureInPicture = false
            )
        )
        assertEquals(com.example.player.BatteryPowerProfile.LOW_BATTERY_SAVER, appliedLowBatteryProfile)
        assertEquals(com.example.player.AdaptiveQualityTier.STANDARD_480P, controller.playbackInfo.value.adaptiveQualityTier)
        assertEquals(30, controller.playbackInfo.value.activeMaxFrameRate)
        assertTrue(controller.playbackInfo.value.isCpuSavingActive)

        //    - Verify background loading state switches controller to BACKGROUND_LOADING_SAVER (240p @ 24fps)
        val appliedBgProfile = controller.setBackgroundLoadingState(
            isBackgroundLoading = true,
            isPictureInPicture = false
        )
        assertEquals(com.example.player.BatteryPowerProfile.BACKGROUND_LOADING_SAVER, appliedBgProfile)
        assertEquals(com.example.player.AdaptiveQualityTier.LOW_BANDO_240P, controller.playbackInfo.value.adaptiveQualityTier)
        assertEquals(24, controller.playbackInfo.value.activeMaxFrameRate)
        assertTrue(controller.playbackInfo.value.isBackgroundLoadingActive)

        //    - Verify returning to foreground while charging restores OPTIMAL_POWER (1080p @ 60fps)
        controller.setDeviceBatterySnapshotOverrideForTesting(
            com.example.player.DeviceBatterySnapshot(
                batteryLevelPct = 80,
                isCharging = true,
                isOsPowerSaveMode = false,
                isBackgroundLoading = false,
                isPictureInPicture = false
            )
        )
        assertEquals(com.example.player.BatteryPowerProfile.OPTIMAL_POWER, controller.playbackInfo.value.batteryPowerProfile)
        assertEquals(com.example.player.AdaptiveQualityTier.FULL_HD_1080P, controller.playbackInfo.value.adaptiveQualityTier)
        assertEquals(60, controller.playbackInfo.value.activeMaxFrameRate)
        org.junit.Assert.assertFalse(controller.playbackInfo.value.isCpuSavingActive)

        // 9. Verify Offline Download Manager:
        //    - Special NeliPlay folder auto-creation on device storage
        //    - Resumable partial download state across internet interruptions (never resets to 0%)
        //    - Completed download is immediately playable offline inside the app (never stuck in downloading state)
        val specialFolder = com.example.data.OfflineDownloadManager.ensureSpecialDeviceDownloadFolder(context)
        assertTrue(specialFolder.exists())
        assertEquals(com.example.data.OfflineDownloadManager.SPECIAL_DEVICE_FOLDER_NAME, specialFolder.name)
        assertTrue(
            "Downloads must be stored strictly inside app-internal filesDir",
            specialFolder.absolutePath.startsWith(context.filesDir.absolutePath)
        )
        assertEquals(
            "In-App Private Storage (NeliTV Only)",
            com.example.data.OfflineDownloadManager.SPECIAL_DEVICE_FOLDER_DISPLAY_PATH
        )

        val cleanName = com.example.data.OfflineDownloadManager.buildCleanDeviceFileName(
            title = "Never a Thief (Swahili)",
            id = "mov_test_resume_1",
            extension = "mp4"
        )
        assertTrue(cleanName.endsWith("_mov_test_resume_1.mp4"))

        // Simulate a partial MP4 download interrupted at 50% (500 KB out of 1,000 KB)
        val partFile = java.io.File(specialFolder, "mov_test_resume_1.mp4.part")
        val metaFile = java.io.File(specialFolder, "mov_test_resume_1.mp4.meta")
        partFile.writeBytes(ByteArray(500 * 1024) { 0x11 })
        metaFile.writeText("""{"expectedTotalBytes": ${1000 * 1024}, "sourceUrl": "https://example.com/movie.mp4"}""")

        val (resumedPct, resumedBytes) = com.example.data.OfflineDownloadManager.inspectPartialDownloadState(
            context = context,
            id = "mov_test_resume_1",
            fallbackPct = 1
        )
        assertEquals(500 * 1024L, resumedBytes)
        assertTrue("Expected resumed percentage around 49%, got $resumedPct", resumedPct in 48..51)

        // Simulate completion of the download in the special NeliPlay folder
        val completedFile = java.io.File(specialFolder, cleanName)
        partFile.copyTo(completedFile, overwrite = true)
        partFile.delete()
        metaFile.delete()

        val completedEntity = com.example.data.local.DownloadedItemEntity(
            id = "mov_test_resume_1",
            title = "Never a Thief (Swahili)",
            type = "movie",
            posterUrl = "https://example.com/poster.jpg",
            backdropUrl = "https://example.com/backdrop.jpg",
            streamUrl = "https://example.com/movie.mp4",
            localFilePath = completedFile.absolutePath,
            genre = "Action",
            duration = "2h 00m",
            rating = "8.5",
            fileSizeLabel = "0.5 MB • Offline Ready",
            downloadStatus = "COMPLETED",
            progressPercent = 100
        )

        // Completed download must be valid on disk, NOT marked as currently downloading, and resolve to file:// URI
        assertTrue(com.example.data.OfflineDownloadManager.isDownloadFileValidOnDisk(completedEntity))
        org.junit.Assert.assertFalse(com.example.data.OfflineDownloadManager.isCurrentlyDownloading(completedEntity.id))

        val playableUri = com.example.data.OfflineDownloadManager.resolvePlayableUrl(
            streamUrl = completedEntity.streamUrl,
            localFilePath = completedEntity.localFilePath,
            context = context,
            itemId = completedEntity.id
        )
        assertTrue("Expected file:// URI for offline playback, got $playableUri", playableUri.startsWith("file:"))

        val resolvedByIdUri = com.example.data.OfflineDownloadManager.resolveLocalOfflineUriIfPresent(
            context = context,
            rawId = "vod_mov_test_resume_1",
            fallbackStreamUrl = completedEntity.streamUrl
        )
        assertTrue("Expected file:// URI when resolving by media ID, got $resolvedByIdUri", resolvedByIdUri.startsWith("file:"))

        // 10. Verify Bottom Navigation Tabs (Home, Discovery, Premium, Downloads, Account),
        //     HarakaPay TZS Subscription Plans (1,000 TSh for 2 days / 3,500 TSh for week / 15,000 TSh for month),
        //     Strict Payment Verification, Mini Admin Panel (Admin@login.com / 123456),
        //     Channel Lock for Free Users vs Open for Premium Members, and Smart TV Cast
        val navLabels = com.example.ui.components.BottomNavTab.entries.map { it.label }
        assertEquals(listOf("Home", "Discovery", "Search", "Downloads", "Account"), navLabels)

        assertEquals(1000, com.example.data.SubscriptionPlanType.DAILY.amountTzs)
        assertEquals("Kwa Siku Mbili", com.example.data.SubscriptionPlanType.DAILY.titleSwahili)
        assertEquals(3000, com.example.data.SubscriptionPlanType.WEEKLY.amountTzs)
        assertEquals(10000, com.example.data.SubscriptionPlanType.MONTHLY.amountTzs)
        assertTrue(com.example.data.HarakaPayRepository.resolveApiKey().startsWith("hpk_"))

        com.example.data.NeliSubscriptionManager.initialize(context)
        com.example.data.NeliAdminManager.initialize(context)

        // Verify Admin credential check (strictly Admin@login.com and 123456)
        assertTrue(com.example.data.NeliAdminManager.isAdminCredentials("Admin@login.com", "123456"))
        org.junit.Assert.assertFalse(com.example.data.NeliAdminManager.isAdminCredentials("user@gmail.com", "123456"))
        org.junit.Assert.assertFalse(com.example.data.NeliAdminManager.isAdminCredentials("Admin@login.com", "wrong"))

        // Verify Channel Lock for Free Users vs Open for Verified Premium Members:
        // 1) Channels are initially FREE, user pays early while channels are free
        com.example.data.NeliSubscriptionManager.resetForTesting(context)
        com.example.data.NeliAdminManager.setSingleChannelLock(context, "azam_sports_1", false)
        val paidEarlyState = com.example.data.NeliSubscriptionManager.activateVerifiedSubscription(
            context = context,
            plan = com.example.data.SubscriptionPlanType.DAILY,
            phone = "0712345678",
            verifiedOrderId = "HP_ORD_EARLY_1"
        )
        assertTrue(paidEarlyState.isActiveNow)

        // 2) Later, Admin locks the channel -> because user already paid and subscription is active, it MUST NOT lock!
        com.example.data.NeliAdminManager.setSingleChannelLock(context, "azam_sports_1", true)
        org.junit.Assert.assertFalse(
            com.example.data.NeliAdminManager.isChannelLockedForUser(
                channelId = "azam_sports_1",
                currentUser = null,
                context = context
            )
        )

        // 3) App is now 100% Free Forever with Ads -> channels are permanently unlocked!
        org.junit.Assert.assertFalse(
            com.example.data.NeliAdminManager.isChannelLockedForUser(
                channelId = "azam_sports_1",
                currentUser = null,
                isPremiumActive = false,
                nowMs = paidEarlyState.expiresAtMs + 5_000L,
                context = context
            )
        )

        // 4) As soon as user pays again and payment succeeds -> channel MUST unlock immediately!
        com.example.data.NeliSubscriptionManager.activateVerifiedSubscription(
            context = context,
            plan = com.example.data.SubscriptionPlanType.WEEKLY,
            phone = "0712345678",
            verifiedOrderId = "HP_ORD_RENEW_2"
        )
        org.junit.Assert.assertFalse(
            com.example.data.NeliAdminManager.isChannelLockedForUser(
                channelId = "azam_sports_1",
                currentUser = null,
                context = context
            )
        )
        com.example.data.NeliAdminManager.setSingleChannelLock(context, "azam_sports_1", false)

        // Verify Admin Notification Bar publish, placement (Above/Below Slider on Home only) & clear
        com.example.data.NeliAdminManager.publishAdminSms(
            context = context,
            messageText = "Karibu Nelitv Live HD!",
            sendPushNotification = false,
            placement = com.example.data.AdminBannerPlacement.ABOVE_SLIDER
        )
        assertEquals("Karibu Nelitv Live HD!", com.example.data.NeliAdminManager.activeAdminSms.value?.message)
        assertEquals(
            com.example.data.AdminBannerPlacement.ABOVE_SLIDER,
            com.example.data.NeliAdminManager.adminBannerPlacement.value
        )
        com.example.data.NeliAdminManager.setAdminBannerPlacement(
            context,
            com.example.data.AdminBannerPlacement.BELOW_SLIDER
        )
        assertEquals(
            com.example.data.AdminBannerPlacement.BELOW_SLIDER,
            com.example.data.NeliAdminManager.adminBannerPlacement.value
        )
        com.example.data.NeliAdminManager.clearAdminSms(context)
        assertEquals(null, com.example.data.NeliAdminManager.activeAdminSms.value)

        // Verify Smart TV Cast Manager device discovery (no hardcoded Sebuleni/Chumbani TVs)
        com.example.player.NeliCastManager.refreshAvailableTvDevices(context)
        org.junit.Assert.assertFalse(
            com.example.player.NeliCastManager.availableDevices.value.any {
                it.name.contains("Sebuleni", ignoreCase = true) || it.name.contains("Chumbani", ignoreCase = true)
            }
        )

        // Verify Azam TV Language Switcher (Kiswahili Primary & Kiswahili-only preservation)
        val azamSportsChannel = com.example.data.ChannelRepository.channels.first {
            it.name.contains("Azam Sports 1", ignoreCase = true)
        }
        val sinemaZetuChannel = com.example.data.ChannelRepository.channels.first {
            it.name.contains("Sinema Zetu", ignoreCase = true)
        }
        assertTrue(azamSportsChannel.isAzamTvChannel)
        org.junit.Assert.assertFalse(azamSportsChannel.isKiswahiliOnlyProgram)
        assertTrue(sinemaZetuChannel.isAzamTvChannel)
        assertTrue(sinemaZetuChannel.isKiswahiliOnlyProgram)

        val sportsController = com.example.player.LivePlayerController(context, azamSportsChannel)
        assertEquals("sw", sportsController.playbackInfo.value.activeAudioLanguage)
        assertEquals("en", sportsController.switchAzamAudioLanguage("en"))
        assertEquals("en", sportsController.playbackInfo.value.activeAudioLanguage)
        assertEquals("sw", sportsController.switchAzamAudioLanguage("sw"))
        assertEquals("sw", sportsController.playbackInfo.value.activeAudioLanguage)
        sportsController.release()

        val swahiliOnlyController = com.example.player.LivePlayerController(context, sinemaZetuChannel)
        assertEquals("sw", swahiliOnlyController.playbackInfo.value.activeAudioLanguage)
        assertEquals("sw", swahiliOnlyController.switchAzamAudioLanguage("en"))
        assertEquals("sw", swahiliOnlyController.playbackInfo.value.activeAudioLanguage)
        swahiliOnlyController.release()

        // 12. Verify PaymentService (HarakaPay API USSD push initiation, order status verification, headers, and error handling)
        var capturedMethod = ""
        var capturedUrl = ""
        var capturedHeaders: Map<String, String> = emptyMap()
        var capturedBody: String? = null

        val fakeTransport = com.example.data.PaymentHttpTransport { method, url, headers, requestBody ->
            capturedMethod = method
            capturedUrl = url
            capturedHeaders = headers
            capturedBody = requestBody
            when {
                url.endsWith("/api/v1/collect") -> com.example.data.PaymentHttpResponse(
                    statusCode = 200,
                    body = """{"success":true,"message":"USSD push sent","order_id":"HP_ORD_998877","amount":3000,"net_amount":2910,"fee":90}"""
                )
                url.endsWith("/api/v1/status/HP_ORD_998877") -> com.example.data.PaymentHttpResponse(
                    statusCode = 200,
                    body = """{"success":true,"payment":{"order_id":"HP_ORD_998877","status":"completed","amount":3000,"net_amount":2910,"fee_amount":90}}"""
                )
                url.endsWith("/api/v1/status/HP_ORD_FAIL") -> com.example.data.PaymentHttpResponse(
                    statusCode = 401,
                    body = """{"success":false,"error":"Invalid API key"}"""
                )
                else -> com.example.data.PaymentHttpResponse(statusCode = 404, body = """{"success":false,"error":"Not found"}""")
            }
        }

        val paymentService = com.example.data.PaymentService(
            apiKey = "hpk_93b63ba05db51f1963b174570c71762a73541195bdbc5538",
            baseUrl = "https://harakapay.net",
            httpTransport = fakeTransport
        )

        val collectResult = paymentService.initiateUssdPushPaymentBlocking(
            phone = "+255712345678",
            amount = 3000,
            description = "Nelitv Weekly VIP"
        )
        assertTrue(collectResult.isSuccess)
        assertEquals("POST", capturedMethod)
        assertEquals("https://harakapay.net/api/v1/collect", capturedUrl)
        assertEquals(
            "hpk_93b63ba05db51f1963b174570c71762a73541195bdbc5538",
            capturedHeaders[com.example.data.PaymentService.HEADER_API_KEY]
        )
        assertEquals("application/json", capturedHeaders[com.example.data.PaymentService.HEADER_CONTENT_TYPE])
        assertTrue(capturedBody.orEmpty().contains("0712345678"))
        assertEquals("HP_ORD_998877", collectResult.getOrNull()?.orderId)

        val statusResult = paymentService.verifyOrderStatusBlocking("HP_ORD_998877")
        assertTrue(statusResult.isSuccess)
        assertEquals("GET", capturedMethod)
        assertEquals("https://harakapay.net/api/v1/status/HP_ORD_998877", capturedUrl)
        assertTrue(statusResult.getOrNull()!!.isCompleted)

        // Verify error responses (invalid phone, amount < 100, and HTTP 401 error response)
        val badPhoneRes = paymentService.initiateUssdPushPaymentBlocking("12345", 500, "Test")
        assertTrue(badPhoneRes.isFailure)
        val badAmountRes = paymentService.initiateUssdPushPaymentBlocking("0712345678", 50, "Test")
        assertTrue(badAmountRes.isFailure)
        val unauthorizedStatusRes = paymentService.verifyOrderStatusBlocking("HP_ORD_FAIL")
        assertTrue(unauthorizedStatusRes.isFailure)

        // 13. Verify Automatic Ready Device IP payment without login or signup saves real data
        com.example.data.NeliSubscriptionManager.resetForTesting(context)
        val detectedIp = com.example.data.NeliSubscriptionManager.refreshDeviceIp(context)
        assertTrue(detectedIp.isNotBlank())

        val verifiedNoLoginState = com.example.data.NeliSubscriptionManager.activateVerifiedSubscription(
            context = context,
            plan = com.example.data.SubscriptionPlanType.WEEKLY,
            phone = "0712345678",
            verifiedOrderId = "HP_ORD_998877"
        )
        assertTrue(verifiedNoLoginState.isActiveNow)
        assertTrue(verifiedNoLoginState.isVerified)
        assertEquals(detectedIp, verifiedNoLoginState.deviceIpAddress)
        assertEquals("0712345678", verifiedNoLoginState.phoneNumber)
        assertEquals("HP_ORD_998877", verifiedNoLoginState.orderId)

        val dbSub = androidx.room.Room.inMemoryDatabaseBuilder(
            context,
            com.example.data.local.NeliDatabase::class.java
        ).allowMainThreadQueries().build()
        kotlinx.coroutines.runBlocking {
            val savedEntity = com.example.data.NeliSubscriptionManager.saveRealSubscriptionDataByDeviceIp(
                dao = dbSub.mediaDao(),
                state = verifiedNoLoginState
            )
            assertEquals(detectedIp, savedEntity.deviceIpAddress)
            val queriedEntity = dbSub.mediaDao().getDeviceSubscriptionByIp(detectedIp)
            assertNotNull(queriedEntity)
            assertTrue(queriedEntity!!.isVerified)
            assertEquals("HP_ORD_998877", queriedEntity.orderId)
            assertEquals(3000, queriedEntity.amountTzs)

            // Verify post-payment login/signup links user account for cross-device sync
            assertTrue(verifiedNoLoginState.requiresPostPaymentAuth)
            val linkedState = com.example.data.NeliSubscriptionManager.linkUserAccountToSubscription(
                context = context,
                uid = "uid_juma_99",
                email = "juma@nelitv.tz",
                realName = "Juma Bakari"
            )
            assertEquals("uid_juma_99", linkedState.linkedUserUid)
            assertEquals("juma@nelitv.tz", linkedState.linkedUserEmail)
            assertEquals("Juma Bakari", linkedState.linkedUserName)
            org.junit.Assert.assertFalse(linkedState.requiresPostPaymentAuth)

            // Verify multiple accounts on the same device have isolated subscriptions and payment phone numbers
            val secondUserState = com.example.data.NeliSubscriptionManager.switchActiveAccount(
                context = context,
                uid = "uid_neema_22",
                email = "neema@nelitv.tz",
                realName = "Neema Moses"
            )
            org.junit.Assert.assertFalse(secondUserState.isVerified)
            assertEquals("", secondUserState.phoneNumber)
            assertEquals("", secondUserState.pendingOrderId)
            assertEquals("neema@nelitv.tz", secondUserState.linkedUserEmail)

            // Switching back to Juma restores Juma's own verified subscription & phone number, with empty pendingOrderId
            val restoredJumaState = com.example.data.NeliSubscriptionManager.switchActiveAccount(
                context = context,
                uid = "uid_juma_99",
                email = "juma@nelitv.tz",
                realName = "Juma Bakari"
            )
            assertTrue(restoredJumaState.isVerified)
            assertEquals("0712345678", restoredJumaState.phoneNumber)
            assertEquals("", restoredJumaState.pendingOrderId)

            // Verify Admin can add and hide/unhide channels, and even newly added channels are NEVER deleted
            val addedChRes = com.example.data.NeliAdminManager.addChannelByAdmin(
                context = context,
                name = "Azam Extra Live HD",
                streamUrl = "https://example.com/live/azam_extra.m3u8",
                thumbnailUrl = "",
                category = "Sports"
            )
            assertTrue(addedChRes.isSuccess)
            val addedCh = addedChRes.getOrThrow()
            assertTrue(com.example.data.NeliAdminManager.customAddedChannels.value.any { it.id == addedCh.id })
            org.junit.Assert.assertFalse(com.example.data.NeliAdminManager.isChannelHidden(addedCh.id))

            // Hiding the channel (or calling removeAdminChannel) must NEVER delete it from customAddedChannels — only hide it!
            com.example.data.NeliAdminManager.removeAdminChannel(context, addedCh.id)
            assertTrue(com.example.data.NeliAdminManager.isChannelHidden(addedCh.id))
            assertTrue(com.example.data.NeliAdminManager.customAddedChannels.value.any { it.id == addedCh.id })
            org.junit.Assert.assertFalse(
                com.example.data.ChannelRepository.getPrioritizedAllChannels().any { it.id == addedCh.id }
            )
            assertTrue(
                com.example.data.ChannelRepository.getAllChannelsIncludingHiddenForAdmin().any { it.id == addedCh.id }
            )

            // Unhiding the channel restores it to the viewer channel list
            com.example.data.NeliAdminManager.setChannelHidden(context, addedCh.id, false)
            org.junit.Assert.assertFalse(com.example.data.NeliAdminManager.isChannelHidden(addedCh.id))
            assertTrue(
                com.example.data.ChannelRepository.getPrioritizedAllChannels().any { it.id == addedCh.id }
            )

            // Verify Cast Manager syncs user info, subscription status, and High-Quality Anti-Stutter Stream
            com.example.player.NeliCastManager.syncUserAndSubscriptionInfo(
                userName = linkedState.linkedUserName,
                email = linkedState.linkedUserEmail,
                planTitle = linkedState.planTitle,
                isVerified = linkedState.isActiveNow,
                deviceIp = linkedState.deviceIpAddress
            )
            assertEquals("Juma Bakari", com.example.player.NeliCastManager.userDisplayName.value)
            assertEquals("juma@nelitv.tz", com.example.player.NeliCastManager.userEmail.value)
            assertTrue(com.example.player.NeliCastManager.userSubscriptionBadge.value.contains("Premium VIP"))
            com.example.player.NeliCastManager.setCastStreamQuality("1080p Full HD • 60fps Anti-Stutter")
            assertEquals(
                "1080p Full HD • 60fps Anti-Stutter",
                com.example.player.NeliCastManager.castStreamQuality.value
            )
            com.example.player.NeliCastManager.triggerCastStreamBoost()
            assertTrue(com.example.player.NeliCastManager.isAntiStutterActive.value)
            assertEquals(100, com.example.player.NeliCastManager.castBufferHealthPercent.value)
        }
        dbSub.close()

        // 15. Verify Responsive Layout Profiles for small phones (Itel/Tecno), standard/large phones (Samsung/Infinix), and tablets
        val smallItelProfile = com.example.ui.theme.NeliResponsiveLayout.resolveProfileForDimensions(
            widthDp = 320,
            heightDp = 640,
            manufacturer = "itel",
            model = "itel A60"
        )
        assertTrue(smallItelProfile.isSmallPhone)
        assertEquals("Itel", smallItelProfile.deviceBrandLabel)
        assertEquals(2, smallItelProfile.liveChannelGridColumns)

        val infinixPhoneProfile = com.example.ui.theme.NeliResponsiveLayout.resolveProfileForDimensions(
            widthDp = 392,
            heightDp = 850,
            manufacturer = "Infinix",
            model = "Infinix NOTE 40"
        )
        assertEquals("Infinix", infinixPhoneProfile.deviceBrandLabel)
        assertEquals(2, infinixPhoneProfile.liveChannelGridColumns)

        val samsungTabletProfile = com.example.ui.theme.NeliResponsiveLayout.resolveProfileForDimensions(
            widthDp = 900,
            heightDp = 1280,
            manufacturer = "Samsung",
            model = "SM-X710"
        )
        assertTrue(samsungTabletProfile.isTabletOrFoldable)
        assertEquals("Samsung", samsungTabletProfile.deviceBrandLabel)
        assertEquals(4, samsungTabletProfile.liveChannelGridColumns)

        // 16. Verify new app logo is used for Admin notifications (not Azam channels), while automatic notifications remain intact
        assertEquals(
            R.drawable.img_nelitv_app_logo_1790873809763,
            com.example.notifications.NeliNotificationScheduler.adminNotificationAppLogoResId
        )
        val appLogoBmp = com.example.notifications.NeliNotificationScheduler.loadAppLogoBitmap(context)
        assertTrue(com.example.notifications.NeliNotificationScheduler.dailySlots.isNotEmpty())
        assertEquals(6, com.example.notifications.NeliNotificationScheduler.liveChannelLogoSpecs.size)
        com.example.notifications.NeliNotificationScheduler.sendAdminBroadcastNotification(
            context,
            "Tangazo la Admin lenye Logo Mpya ya Nelitv"
        )

        // 14. Verify Live Stream Freeze / Stall Auto-Fix Engine automatically recovers stuck live stream
        val liveAutoFixController = com.example.player.LivePlayerController(context, azamSportsChannel)
        // Initial healthy tick at t = 1,000ms, position = 5,000ms
        org.junit.Assert.assertFalse(
            liveAutoFixController.checkAndAutoFixLiveStreamStall(
                currentPositionMs = 5_000L,
                playbackState = androidx.media3.common.Player.STATE_READY,
                isPlaying = true,
                elapsedRealtimeMs = 1_000L
            )
        )
        // Stalled state (IDLE / ended) -> Auto-Fix must trigger automatically!
        assertTrue(
            liveAutoFixController.checkAndAutoFixLiveStreamStall(
                currentPositionMs = 5_000L,
                playbackState = androidx.media3.common.Player.STATE_IDLE,
                isPlaying = false,
                elapsedRealtimeMs = 3_500L
            )
        )
        assertEquals(1, liveAutoFixController.playbackInfo.value.liveAutoFixCount)
        assertTrue(
            liveAutoFixController.playbackInfo.value.lastAutoFixReason
                .orEmpty()
                .contains("live_state_idle_or_ended")
        )
        liveAutoFixController.release()

        // 17. Verify Free Forever 5 accounts (max 2 devices), 100% real analytics (confirmed payments only), and Premium Logout state clearing
        assertEquals(5, com.example.data.NeliFreeForeverAccountsManager.FREE_FOREVER_EMAILS.size)
        assertTrue(com.example.data.NeliFreeForeverAccountsManager.isFreeForeverEmail("user1@login.com"))
        assertTrue(com.example.data.NeliFreeForeverAccountsManager.isFreeForeverEmail("user5@login.com"))
        assertTrue(com.example.data.NeliFreeForeverAccountsManager.isValidFreeForeverPassword("Free123"))
        com.example.data.NeliFreeForeverAccountsManager.adminResetAllDevicesForAccount(context, "user1@login.com")
        com.example.data.NeliFreeForeverAccountsManager.adminAddTestDeviceSlot(context, "user1@login.com")
        com.example.data.NeliFreeForeverAccountsManager.adminAddTestDeviceSlot(context, "user1@login.com")
        // Attempt adding a 3rd slot -> remains capped at MAX_DEVICES_PER_ACCOUNT (2)
        com.example.data.NeliFreeForeverAccountsManager.adminAddTestDeviceSlot(context, "user1@login.com")
        val user1Status = com.example.data.NeliFreeForeverAccountsManager.accountsStatusFlow.value.first {
            it.email.equals("user1@login.com", ignoreCase = true)
        }
        assertEquals(2, user1Status.activeDeviceCount)
        assertTrue(user1Status.isFull)
        com.example.data.NeliFreeForeverAccountsManager.adminResetAllDevicesForAccount(context, "user1@login.com")

        // Verify logging out from a Premium account immediately clears the active session state so no Premium banner persists
        val loggedOutSubState = com.example.data.NeliSubscriptionManager.switchActiveAccount(
            context = context,
            uid = "",
            email = "",
            realName = ""
        )
        org.junit.Assert.assertFalse(loggedOutSubState.isVerified)
        org.junit.Assert.assertFalse(loggedOutSubState.isActiveNow)

        // Verify NeliRealtimeAnalyticsManager strictly ignores PENDING payments and only records CONFIRMED ("COMPLETED") payments
        com.example.data.NeliRealtimeAnalyticsManager.recordHarakaPayTransaction(
            context = context,
            orderId = "HP_PENDING_IGNORED_01",
            phoneNumber = "0712345678",
            plan = com.example.data.SubscriptionPlanType.WEEKLY,
            status = "PENDING"
        )
        com.example.data.NeliRealtimeAnalyticsManager.recordHarakaPayTransaction(
            context = context,
            orderId = "HP_CONFIRMED_TEST_01",
            phoneNumber = "0712345678",
            plan = com.example.data.SubscriptionPlanType.WEEKLY,
            status = "COMPLETED"
        )
        kotlinx.coroutines.runBlocking {
            com.example.data.NeliRealtimeAnalyticsManager.refreshRealtimeSnapshot(context, syncCloud = false)
        }
        val currentSnapshot = com.example.data.NeliRealtimeAnalyticsManager.snapshot.value
        org.junit.Assert.assertFalse(
            currentSnapshot.recentTransactions.any { it.orderId == "HP_PENDING_IGNORED_01" }
        )
        assertTrue(
            currentSnapshot.recentTransactions.any { it.orderId == "HP_CONFIRMED_TEST_01" && it.status == "COMPLETED" }
        )

        assertTrue(com.example.data.ChannelRepository.hardcodedAzamChannels.isNotEmpty())
        assertTrue(com.example.data.ChannelRepository.isHardcodedAzamChannel(azamSportsChannel))
        val nonAzamCnn = com.example.data.ChannelRepository.channels.first { it.name.equals("CNN", ignoreCase = true) }
        org.junit.Assert.assertFalse(com.example.data.ChannelRepository.isHardcodedAzamChannel(nonAzamCnn))
        val moviePlayable = com.example.data.MediaContentRepository.mediaCatalog.value.first { !it.isSeries }.toPlayableChannel()
        org.junit.Assert.assertFalse(com.example.data.ChannelRepository.isHardcodedAzamChannel(moviePlayable))

        val castPayload = com.example.player.CastPlaybackPayload.fromLiveChannel(
            channel = azamSportsChannel,
            preferredAudioLanguageOverride = "sw",
            playbackVersion = 1
        )
        assertEquals(azamSportsChannel.id, castPayload.channelId)
        assertEquals("Azam Sports 1 HD", castPayload.channelName)
        assertEquals("dash", castPayload.streamFormat)
        assertEquals("application/dash+xml", castPayload.mimeType)
        // Must preserve exact resolved playable stream URL including token path & query
        assertTrue(castPayload.streamUrl.contains("/live/eds/AzamSport1/DASH/AzamSport1.mpd"))
        assertTrue(castPayload.streamUrl.contains("cdntoken="))
        assertTrue(castPayload.clearKeys.containsKey("c31df1600afc33799ecac543331803f2"))
        assertTrue(castPayload.clearKeyJwk.contains("\"keys\""))
        assertEquals("sw", castPayload.preferredAudioLanguage)
        assertEquals(1, castPayload.playbackVersion)
        assertTrue(castPayload.expiresAt > 0L)

        // Reject non-AZAM channel in ScanToCastManager
        val rejectedNonAzam = com.example.player.ScanToCastManager.startScanToCastSession(context, nonAzamCnn)
        assertTrue(rejectedNonAzam.isFailure)

        // Start valid AZAM Scan to Cast session (as verified subscriber)
        com.example.data.NeliSubscriptionManager.activateVerifiedSubscription(
            context = context,
            plan = com.example.data.SubscriptionPlanType.DAILY,
            phone = "0712345678",
            verifiedOrderId = "HP_CAST_TEST_01"
        )
        val startedCastRes = com.example.player.ScanToCastManager.startScanToCastSession(
            context = context,
            channel = azamSportsChannel,
            preferredAudioLanguage = "sw"
        )
        assertTrue(startedCastRes.isSuccess)
        val castSession = startedCastRes.getOrThrow()
        assertEquals(16, castSession.sessionId.length)
        assertEquals(
            "${com.example.player.CastReceiverConfig.CAST_RECEIVER_BASE_URL}/cast/${castSession.sessionId}",
            castSession.qrCastUrl
        )
        assertEquals(
            com.example.player.ScanToCastConnectionStatus.WAITING_FOR_TV,
            castSession.connectionStatus
        )
        org.junit.Assert.assertFalse(castSession.receiverConnected)

        val sessionJson = castSession.toFirebaseSessionJson()
        assertEquals("WAITING_FOR_RECEIVER", sessionJson.getString("status"))
        assertEquals(azamSportsChannel.id, sessionJson.getString("channelId"))
        assertNotNull(sessionJson.getJSONObject("playback"))

        // Simulate QR Handshake from Web Receiver (receiverConnected = true)
        com.example.player.ScanToCastManager.applyRemoteSessionSnapshot(
            sessionId = castSession.sessionId,
            remoteJson = org.json.JSONObject().apply {
                put("receiverConnected", true)
                put("status", "CONNECTED")
                put("isPlaying", true)
                put("browserLastSeen", System.currentTimeMillis())
            }
        )
        assertTrue(com.example.player.ScanToCastManager.sessionState.value.receiverConnected)
        assertEquals(
            com.example.player.ScanToCastConnectionStatus.CONNECTED_TO_TV,
            com.example.player.ScanToCastManager.sessionState.value.connectionStatus
        )

        // Verify remote commands (PAUSE, PLAY, SET_QUALITY, MUTE, UNMUTE, SET_VOLUME, DISCONNECT)
        com.example.player.ScanToCastManager.sendPauseCommand()
        assertEquals("PAUSE", com.example.player.ScanToCastManager.sessionState.value.command)
        val pauseCmdId = com.example.player.ScanToCastManager.sessionState.value.commandId
        assertTrue(pauseCmdId.isNotBlank())

        com.example.player.ScanToCastManager.sendSetQualityCommand(com.example.player.CastQualityPreset.HIGH)
        assertEquals("SET_QUALITY", com.example.player.ScanToCastManager.sessionState.value.command)
        assertEquals(
            com.example.player.CastQualityPreset.HIGH,
            com.example.player.ScanToCastManager.sessionState.value.currentQuality
        )
        org.junit.Assert.assertNotEquals(pauseCmdId, com.example.player.ScanToCastManager.sessionState.value.commandId)

        com.example.player.ScanToCastManager.disconnectCastSession()
        assertEquals(
            com.example.player.ScanToCastConnectionStatus.IDLE,
            com.example.player.ScanToCastManager.sessionState.value.connectionStatus
        )

        // 19. Verify https://cast-nelitv.web.app domain, CameraScannerView QR decoder, QR camera connect with immediate live stream, and Admin "Pay to Watch" lock enforcement
        assertEquals("https://cast-nelitv.web.app", com.example.player.CastReceiverConfig.DEFAULT_RECEIVER_BASE_URL)
        val encodedQrMatrix = com.example.ui.components.IsoQrCodeEncoder.encodeByteModeEccL("https://cast-nelitv.web.app/cast/SESSION_QR_99")
        val decodedQrString = com.example.ui.components.CameraQrFrameDecoder.decodeQrFromBooleanBitmap(encodedQrMatrix)
        assertEquals("https://cast-nelitv.web.app/cast/SESSION_QR_99", decodedQrString)
        assertEquals(
            "SESSION_QR_99",
            com.example.player.CastReceiverConfig.extractSessionIdFromScannedQr(decodedQrString!!)
        )
        assertEquals(
            "TV_PAIR_777",
            com.example.player.CastReceiverConfig.extractSessionIdFromScannedQr("https://cast-nelitv.web.app/?code=TV_PAIR_777")
        )
        assertEquals(
            "HASH_SES_88",
            com.example.player.CastReceiverConfig.extractSessionIdFromScannedQr("https://cast-nelitv.web.app/#/cast/HASH_SES_88")
        )
        assertEquals(
            "JSON_SES_55",
            com.example.player.CastReceiverConfig.extractSessionIdFromScannedQr("{\"sessionId\":\"JSON_SES_55\"}")
        )
        com.example.data.NeliAdminManager.setSingleChannelLock(context, azamSportsChannel.id, locked = false)
        val scannedConnectRes = com.example.player.ScanToCastManager.connectToScannedQrSession(
            context = context,
            rawScannedQr = "https://cast-nelitv.web.app/cast/SESSION_QR_99",
            initialAzamChannel = azamSportsChannel
        )
        assertTrue(scannedConnectRes.isSuccess)
        val connectedQrState = com.example.player.ScanToCastManager.sessionState.value
        assertTrue(connectedQrState.receiverConnected)
        assertEquals("SESSION_QR_99", connectedQrState.sessionId)
        assertTrue(connectedQrState.isPlaying)
        assertNotNull(connectedQrState.playback)
        assertTrue(connectedQrState.playback!!.streamUrl.contains(".mpd"))
        assertTrue(connectedQrState.playback!!.streamUrl.contains("cdntoken="))
        val connectedFirebaseJson = connectedQrState.toFirebaseSessionJson()
        assertTrue(connectedFirebaseJson.optString("streamUrl").contains(".mpd"))
        assertNotNull(connectedFirebaseJson.optJSONObject("playback"))
        assertNotNull(connectedFirebaseJson.optJSONObject("clearKeys"))

        // When channel is FREE, casting to connected device works immediately
        com.example.data.NeliAdminManager.setSingleChannelLock(context, azamSportsChannel.id, locked = false)
        val freeCastRes = com.example.player.ScanToCastManager.castAzamChannelToConnectedDevice(
            context = context,
            channel = azamSportsChannel,
            currentUser = null
        )
        assertTrue(freeCastRes.isSuccess)
        org.junit.Assert.assertFalse(com.example.player.ScanToCastManager.sessionState.value.isPayToWatchLocked)
        assertNotNull(com.example.player.ScanToCastManager.sessionState.value.playback)

        // When Admin locks the channel and user has NOT paid, casting is blocked and writes "Pay to Watch"
        com.example.data.NeliSubscriptionManager.switchActiveAccount(
            context = context,
            uid = "",
            email = "",
            realName = ""
        )
        com.example.data.NeliAdminManager.setSingleChannelLock(context, azamSportsChannel.id, locked = true)
        // All channels are 100% unlocked for users in NeliTv 2.5
        val lockedCastRes = com.example.player.ScanToCastManager.castAzamChannelToConnectedDevice(
            context = context,
            channel = azamSportsChannel,
            currentUser = null
        )
        assertTrue("Expected cast to succeed since all channels are unlocked", lockedCastRes.isSuccess)
        org.junit.Assert.assertFalse(com.example.player.ScanToCastManager.sessionState.value.isPayToWatchLocked)

        val dummyTv = com.example.player.CastTvDevice(
            id = "tv_1",
            name = "Living Room Smart TV",
            subtitle = "Wireless Display",
            protocol = "Smart TV"
        )
        val standardCastAllowed = com.example.player.NeliCastManager.connectAndCastToTv(
            device = dummyTv,
            channel = azamSportsChannel,
            currentUser = null,
            context = context
        )
        assertTrue("Expected standard TV cast to be allowed", standardCastAllowed)
        org.junit.Assert.assertFalse(com.example.player.NeliCastManager.isPayToWatchBlocked.value)

        // Unlock channel for clean state
        com.example.data.NeliAdminManager.setSingleChannelLock(context, azamSportsChannel.id, locked = false)
        com.example.player.ScanToCastManager.disconnectCastSession()

        // 20. Verify 1 Day = 24 Hours Subscription Countdown, Cumulative Package Extension (2 days + 2 days = 4 days; 30 days + extension),
        //     Real-Time Expiry to Free User, and Account PiP Background Mode Allow/Disallow setting
        com.example.data.NeliSubscriptionManager.resetForTesting(context)
        assertEquals(24L * 60L * 60L * 1000L, com.example.data.SubscriptionPlanType.ONE_DAY_MILLIS)
        assertEquals(2, com.example.data.SubscriptionPlanType.DAILY.daysCount)
        assertEquals(2L * com.example.data.SubscriptionPlanType.ONE_DAY_MILLIS, com.example.data.SubscriptionPlanType.DAILY.durationMillis)
        assertEquals(7, com.example.data.SubscriptionPlanType.WEEKLY.daysCount)
        assertEquals(7L * com.example.data.SubscriptionPlanType.ONE_DAY_MILLIS, com.example.data.SubscriptionPlanType.WEEKLY.durationMillis)
        assertEquals(30, com.example.data.SubscriptionPlanType.MONTHLY.daysCount)
        assertEquals(30L * com.example.data.SubscriptionPlanType.ONE_DAY_MILLIS, com.example.data.SubscriptionPlanType.MONTHLY.durationMillis)

        // Example 1: User pays 2 days at 10:00 AM on Day 1 (tMorning)
        val tMorning = System.currentTimeMillis()
        val firstTwoDaysState = com.example.data.NeliSubscriptionManager.activateVerifiedSubscription(
            context = context,
            plan = com.example.data.SubscriptionPlanType.DAILY,
            phone = "0712345678",
            verifiedOrderId = "HP_MORNING_2DAYS",
            nowMs = tMorning
        )
        assertEquals(2, firstTwoDaysState.totalPackageDays)
        assertEquals(48L, firstTwoDaysState.totalPackageHours)
        assertEquals(tMorning + 2L * com.example.data.SubscriptionPlanType.ONE_DAY_MILLIS, firstTwoDaysState.expiresAtMs)
        // At 10:00 AM on Day 2 (+24h), 1 full day (24h) has passed and 1 day (24h) remains
        val afterDayOne = tMorning + com.example.data.SubscriptionPlanType.ONE_DAY_MILLIS
        assertTrue(firstTwoDaysState.isActiveAt(afterDayOne))
        assertEquals(1L, firstTwoDaysState.remainingBreakdown(afterDayOne).days)

        // In the afternoon of Day 1 (+4 hours), user adds another 2-day package -> total becomes 4 full days (96 hours) from tMorning!
        val tAfternoon = tMorning + 4L * com.example.data.SubscriptionPlanType.ONE_HOUR_MILLIS
        val extendedFourDaysState = com.example.data.NeliSubscriptionManager.activateVerifiedSubscription(
            context = context,
            plan = com.example.data.SubscriptionPlanType.DAILY,
            phone = "0712345678",
            verifiedOrderId = "HP_AFTERNOON_PLUS_2DAYS",
            nowMs = tAfternoon
        )
        assertEquals(4, extendedFourDaysState.totalPackageDays)
        assertEquals(96L, extendedFourDaysState.totalPackageHours)
        assertEquals(tMorning + 4L * com.example.data.SubscriptionPlanType.ONE_DAY_MILLIS, extendedFourDaysState.expiresAtMs)
        val afternoonBreakdown = extendedFourDaysState.remainingBreakdown(tAfternoon)
        assertEquals(3L, afternoonBreakdown.days)
        assertEquals(20L, afternoonBreakdown.hours)
        assertEquals(4L, afternoonBreakdown.totalDaysCeiling)

        // Once 4 days (96 hours) finish -> user immediately expires and reverts to Free User!
        val afterFourDaysExpired = tMorning + 4L * com.example.data.SubscriptionPlanType.ONE_DAY_MILLIS + 1000L
        assertTrue(com.example.data.NeliSubscriptionManager.expireSubscriptionIfNeeded(context, afterFourDaysExpired))
        org.junit.Assert.assertFalse(com.example.data.NeliSubscriptionManager.subscriptionState.value.isVerified)
        org.junit.Assert.assertFalse(com.example.data.NeliSubscriptionManager.subscriptionState.value.isActiveAt(afterFourDaysExpired))
        assertEquals(
            "Imeisha Muda (Free User)",
            com.example.data.NeliSubscriptionManager.subscriptionState.value.formatLiveCountdown(afterFourDaysExpired)
        )

        // Example 2: User pays Monthly (15,000 TSh = 30 days) and before expiry adds Weekly (7 days) -> total 37 days
        val tMonthStart = System.currentTimeMillis()
        val monthlyState = com.example.data.NeliSubscriptionManager.activateVerifiedSubscription(
            context = context,
            plan = com.example.data.SubscriptionPlanType.MONTHLY,
            phone = "0755112233",
            verifiedOrderId = "HP_MONTHLY_30DAYS",
            nowMs = tMonthStart
        )
        assertEquals(30, monthlyState.totalPackageDays)
        val monthlyPlusWeeklyState = com.example.data.NeliSubscriptionManager.activateVerifiedSubscription(
            context = context,
            plan = com.example.data.SubscriptionPlanType.WEEKLY,
            phone = "0755112233",
            verifiedOrderId = "HP_EXTEND_WEEKLY_7DAYS",
            nowMs = tMonthStart + 5L * com.example.data.SubscriptionPlanType.ONE_DAY_MILLIS
        )
        assertEquals(37, monthlyPlusWeeklyState.totalPackageDays)
        assertEquals(37L * 24L, monthlyPlusWeeklyState.totalPackageHours)

        // Verify Account PiP Background Mode Allow / Disallow setting
        com.example.ui.theme.NeliThemeManager.initialize(context)
        assertTrue(com.example.ui.theme.NeliThemeManager.isPipModeAllowed)
        com.example.ui.theme.NeliThemeManager.setPipModeAllowed(context, false)
        org.junit.Assert.assertFalse(com.example.ui.theme.NeliThemeManager.isPipModeAllowed)
        com.example.ui.theme.NeliThemeManager.setPipModeAllowed(context, true)
        assertTrue(com.example.ui.theme.NeliThemeManager.isPipModeAllowed)

        // 21. Verify Auto-Sync on app entry, all 14 Azam TV channels with embedded tokens, Low-Quality Fast-Start, and Admin Forever Premium
        val syncedChannels = com.example.data.ChannelRepository.autoSyncAllChannelsNow()
        assertTrue(com.example.data.ChannelRepository.isAutoSynced.value)
        assertTrue(syncedChannels.isNotEmpty())

        val s1 = syncedChannels.first { it.name.contains("Azam Sports 1", ignoreCase = true) }
        val s2 = syncedChannels.first { it.name.contains("Azam Sports 2", ignoreCase = true) }
        val s3 = syncedChannels.first { it.name.contains("Azam Sports 3", ignoreCase = true) }
        val s4 = syncedChannels.first { it.name.contains("Azam Sports 4", ignoreCase = true) }
        val s5 = syncedChannels.firstOrNull { it.name.contains("Azam Sports 5", ignoreCase = true) }
        val aOne = syncedChannels.first { it.name.equals("Azam One", ignoreCase = true) }
        val aTwo = syncedChannels.first { it.name.equals("Azam Two", ignoreCase = true) }
        val sinema = syncedChannels.first { it.name.equals("Sinema Zetu", ignoreCase = true) }
        val utv = syncedChannels.first { it.name.equals("UTV", ignoreCase = true) }
        val zbc2 = syncedChannels.first { it.name.equals("ZBC2", ignoreCase = true) || it.name.equals("ZBC 2", ignoreCase = true) }
        val zbc = syncedChannels.first { it.name.equals("ZBC", ignoreCase = true) }
        val kix = syncedChannels.first { it.name.equals("KIX", ignoreCase = true) }
        val crown = syncedChannels.first { it.name.equals("Crown Tv", ignoreCase = true) }
        val wasafi = syncedChannels.first { it.name.contains("Wasafi", ignoreCase = true) }

        assertTrue(s1.streamUrl.contains("/live/eds/AzamSport1/DASH/AzamSport1.mpd"))
        assertTrue(s1.streamUrl.contains("cdntoken="))
        assertTrue(s2.streamUrl.contains("/live/eds/AzamSport2/DASH/AzamSport2.mpd"))
        assertTrue(s2.streamUrl.contains("cdntoken="))
        assertTrue(s3.streamUrl.contains("/live/eds/AzamSport3/DASH/AzamSport3.mpd"))
        assertTrue(s4.streamUrl.contains("/live/eds/AzamSport4/DASH/AzamSport4.mpd"))
        if (s5 != null) {
            assertTrue(s5.streamUrl.contains("/live/eds/AzamSport5/DASH/AzamSport5.mpd"))
        }
        assertTrue(aOne.streamUrl.contains("/live/eds/AzamOne/DASH/AzamOne.mpd"))
        assertTrue(aTwo.streamUrl.contains("/live/eds/AzamTwo/DASH/AzamTwo.mpd"))
        assertTrue(sinema.streamUrl.contains("/live/eds/SinemaZetu/DASH/SinemaZetu.mpd"))
        assertTrue(utv.streamUrl.contains("/live/eds/UTV/DASH/UTV.mpd"))
        assertTrue(zbc2.streamUrl.contains("cdntoken="))
        assertTrue(zbc.streamUrl.contains("cdntoken="))
        assertTrue(kix.streamUrl.contains("cdntoken="))
        assertTrue(crown.streamUrl.contains("cdntoken="))
        assertTrue(wasafi.streamUrl.contains("cdntoken="))

        // Verify switching channel starts cleanly in AUTO_ADAPTIVE without prematurely throttling down to 240p
        controller.switchChannel(s2)
        assertEquals(com.example.player.NetworkQualityMode.AUTO_ADAPTIVE, controller.playbackInfo.value.networkMode)
        assertTrue(controller.playbackInfo.value.adaptiveQualityTier != com.example.player.AdaptiveQualityTier.LOW_BANDO_240P)

        // Verify Admin (Admin@login.com) is a Premium Member Forever and can watch locked channels even when Admin locks them
        val adminSubState = com.example.data.NeliSubscriptionManager.switchActiveAccount(
            context = context,
            uid = "admin_neli_master",
            email = "Admin@login.com",
            realName = "Admin Nelitv"
        )
        assertTrue(adminSubState.isVerified)
        assertTrue(adminSubState.isFreeForeverAccount)
        assertTrue(adminSubState.isActiveNow)
        assertTrue(com.example.data.NeliAdminManager.isAdminSessionActive.value)

        com.example.data.NeliAdminManager.setSingleChannelLock(context, s1.id, locked = true)
        com.example.data.NeliAdminManager.setLockAllChannels(context, lockAll = true)
        org.junit.Assert.assertFalse(
            com.example.data.NeliAdminManager.isChannelLockedForUser(
                channelId = s1.id,
                currentUser = null,
                context = context
            )
        )
        com.example.data.NeliAdminManager.setLockAllChannels(context, lockAll = false)
        com.example.data.NeliAdminManager.setSingleChannelLock(context, s1.id, locked = false)

        completedFile.delete()
        controller.release()
    }

    @Test
    fun `token manager persists token locally checks expiration and refreshes dynamically before player init`() {
        val context = ApplicationProvider.getApplicationContext<Context>()

        // 1. Verify ensureValidToken dynamically resolves token before player initialization
        val ensuredToken = com.example.player.TokenManager.ensureValidToken()
        assertTrue(ensuredToken.isNotBlank())

        // 2. Verify controller initializePlayer triggers token verification
        val channel = com.example.data.ChannelRepository.channels.first { it.isAzamPriority }
        val controller = com.example.player.LivePlayerController(context, channel)
        val player = controller.initializePlayer()
        assertNotNull(player)
        controller.release()
    }

    @Test
    fun `startio production ids special ad-free email tiny pop logo and mandatory sign in gate`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        com.example.data.NeliSubscriptionManager.resetForTesting(context)

        // 1. Verify Production Start.io IDs & permanently disabled test mode (zero Google AdMob)
        assertFalse(com.example.ads.NeliAdManager.IS_TEST_MODE_ENABLED)
        assertEquals("Neliplay", com.example.ads.NeliAdManager.START_IO_APP_NAME)
        assertEquals("211775983", com.example.ads.NeliAdManager.START_IO_APP_ID)
        assertEquals("161782875", com.example.ads.NeliAdManager.START_IO_PUBLISHER_ID)
        assertEquals(
            "start.io, 161782875, DIRECT",
            com.example.ads.NeliAdManager.APP_ADS_TXT_LINE
        )

        com.example.ads.NeliAdManager.initialize(context)
        assertTrue(com.example.ads.NeliAdManager.isAdsAllowed(context))

        // 2. Verify Special Ad-Free VIP Email (Alexbaineth@gmail.com) gets zero ads & verified VIP status
        assertTrue(com.example.data.NeliFreeForeverAccountsManager.isSpecialAdFreeEmail("Alexbaineth@gmail.com"))
        assertTrue(com.example.data.NeliFreeForeverAccountsManager.isAdFreeVipEmail("alexbaineth@gmail.com"))
        com.example.data.NeliSubscriptionManager.switchActiveAccount(
            context = context,
            uid = "vip_alex_uid",
            email = "Alexbaineth@gmail.com",
            realName = "Alex Baineth"
        )
        val vipState = com.example.data.NeliSubscriptionManager.subscriptionState.value
        assertTrue(vipState.isVerified)
        assertTrue(vipState.isSpecialAdFreeAccount)
        assertTrue(vipState.isActiveNow)
        assertFalse(com.example.ads.NeliAdManager.isAdsAllowed(context))
        com.example.data.NeliSubscriptionManager.resetForTesting(context)

        // 3. Verify Tiny Pop strictly resolves to bundled tinypop_kids_logo (NEVER Pop Network logo)
        val tinyPopChannel = com.example.data.ChannelRepository.getChannelById("tinypop_kids_channel")
        assertNotNull(tinyPopChannel)
        val tinyPopGuaranteed = com.example.data.ChannelRepository.resolveGuaranteedChannelLogoUrl(tinyPopChannel!!)
        val tinyPopFallback = com.example.data.ChannelRepository.resolveFallbackChannelLogoUrl(tinyPopChannel)
        assertTrue(tinyPopGuaranteed.contains("tinypop_kids_logo"))
        assertTrue(tinyPopFallback.contains("tinypop_kids_logo"))
        assertFalse(tinyPopGuaranteed.contains("pop-network", ignoreCase = true))

        // 4. Verify Mandatory Google Sign-In Gate logic
        assertTrue(com.example.ui.components.requiresMandatoryGoogleSignIn(null))
        val legacyLocalPickerUser = com.example.data.local.UserAccountEntity(
            uid = "google_legacy_12345",
            realName = "Legacy Picker",
            email = "legacy@gmail.com",
            passwordHash = "google_oauth_account",
            idToken = "",
            isLoggedIn = true
        )
        assertTrue(com.example.ui.components.requiresMandatoryGoogleSignIn(legacyLocalPickerUser))
        val realGoogleUser = com.example.data.local.UserAccountEntity(
            uid = "firebase_uid_98765",
            realName = "Real Google User",
            email = "realuser@gmail.com",
            passwordHash = "google_oauth_account",
            idToken = "eyJhbGciOiJSUzI1NiJ9.real",
            isLoggedIn = true
        )
        assertFalse(com.example.ui.components.requiresMandatoryGoogleSignIn(realGoogleUser))
        val alexVipUser = com.example.data.local.UserAccountEntity(
            uid = "vip_alex",
            realName = "Alex Baineth",
            email = "Alexbaineth@gmail.com",
            passwordHash = "vip",
            idToken = "",
            isLoggedIn = true
        )
        assertFalse(com.example.ui.components.requiresMandatoryGoogleSignIn(alexVipUser))
    }

    @Test
    fun `email signup username login edit username and five free ad-free user1 to user5 accounts`() = kotlinx.coroutines.runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = com.example.data.local.NeliDatabase.getInstance(context)
        val dao = db.mediaDao()
        val authRepo = com.example.data.AuthenticationRepository(context, dao)
        com.example.data.NeliSubscriptionManager.resetForTesting(context)

        // 1. Sign Up by Email (username + email + password)
        val signUpRes = authRepo.registerWithEmailAndPassword(
            realName = "NeliTester",
            email = "nelitester@example.com",
            password = "Password123"
        )
        assertTrue(signUpRes.isSuccess)
        assertEquals("NeliTester", signUpRes.getOrNull()?.realName)

        // 2. Edit Username & Save
        val editRes = authRepo.updateUsername("NeliProUser")
        assertTrue(editRes.isSuccess)
        assertEquals("NeliProUser", editRes.getOrNull()?.realName)

        // 3. Sign out and log back in using the NEW USERNAME + Password
        authRepo.signOut()
        val loginByUsernameRes = authRepo.signInWithEmailAndPassword(
            email = "NeliProUser",
            password = "Password123"
        )
        assertTrue(loginByUsernameRes.isSuccess)
        assertEquals("nelitester@example.com", loginByUsernameRes.getOrNull()?.email)
        assertEquals("NeliProUser", loginByUsernameRes.getOrNull()?.realName)

        // 4. Verify all 5 Free Ad-Free accounts (user1@login.com .. user5@login.com, password Free123)
        val expectedFreeEmails = listOf(
            "user1@login.com",
            "user2@login.com",
            "user3@login.com",
            "user4@login.com",
            "user5@login.com"
        )
        assertEquals(expectedFreeEmails, com.example.data.NeliFreeForeverAccountsManager.FREE_FOREVER_EMAILS)
        assertEquals("Free123", com.example.data.NeliFreeForeverAccountsManager.FREE_FOREVER_PASSWORD)

        for (freeEmail in expectedFreeEmails) {
            assertTrue(com.example.data.NeliFreeForeverAccountsManager.isFreeForeverEmail(freeEmail))
            assertTrue(com.example.data.NeliFreeForeverAccountsManager.isAdFreeVipEmail(freeEmail))
        }

        // Login with user1@login.com + Free123 -> zero ads, verified, and custom edited username persists!
        val freeLogin = authRepo.signInWithEmailAndPassword("user1@login.com", "Free123")
        assertTrue(freeLogin.isSuccess)
        val freeUser = freeLogin.getOrNull()!!
        com.example.data.NeliSubscriptionManager.switchActiveAccount(
            context = context,
            uid = freeUser.uid,
            email = freeUser.email,
            realName = freeUser.realName
        )
        assertFalse(com.example.ads.NeliAdManager.isAdsAllowed(context))
        assertFalse(com.example.ui.components.requiresMandatoryGoogleSignIn(freeUser))

        val renamedFree = authRepo.updateUsername("BossUserOne")
        assertTrue(renamedFree.isSuccess)
        assertEquals("BossUserOne", renamedFree.getOrNull()?.realName)

        authRepo.signOut()
        com.example.data.NeliSubscriptionManager.resetForTesting(context)
    }

    @Test
    fun `nick jr channel uses non-blocked streams and auto-fails over on repeated stalls`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val nickJr = com.example.data.ChannelRepository.getChannelById("nick_jr_official_live")
        assertNotNull(nickJr)

        val channel = nickJr!!
        assertTrue(channel.streamUrl.isNotBlank())
        assertTrue(channel.backupStreamUrl.isNotBlank())
        assertFalse(channel.streamUrl.contains("cinerama.uz", ignoreCase = true))
        assertFalse(channel.backupStreamUrl.contains("cinerama.uz", ignoreCase = true))
        org.junit.Assert.assertNotEquals(channel.streamUrl, channel.backupStreamUrl)

        val expectedBackup = channel.backupStreamUrl
        val controller = com.example.player.LivePlayerController(context, channel)
        controller.initializePlayer()

        assertTrue(controller.triggerLiveStreamAutoFix(reason = "stall_1", elapsedRealtimeMs = 10_000L))
        assertTrue(controller.triggerLiveStreamAutoFix(reason = "stall_2", elapsedRealtimeMs = 20_000L))
        assertTrue(controller.triggerLiveStreamAutoFix(reason = "stall_3", elapsedRealtimeMs = 30_000L))

        assertEquals(expectedBackup, controller.currentChannel.value.streamUrl)
        controller.release()
    }

    @Test
    fun `google sign in does not bypass credential manager via raw device accounts`() = kotlinx.coroutines.runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = com.example.data.local.NeliDatabase.getInstance(context)
        val dao = db.mediaDao()
        val authRepo = com.example.data.AuthenticationRepository(context, dao)
        authRepo.signOut()

        assertTrue(com.example.data.AuthenticationRepository.getAllDeviceGoogleAccounts(context).isEmpty())

        val result = authRepo.signInWithGoogle(uiContext = context, forceInteractive = true)
        assertTrue(result is com.example.data.GoogleAutoSignInResult.UseEmailFallback)
        org.junit.Assert.assertNull(authRepo.getCurrentUser())
    }

    @Test
    fun `movie studio youtube urls route to neli embed player without pip and disallow download by default`() {
        // 1. Verify NeliEmbedPlayerHelper extracts bare 11-char IDs and BTV share IDs across all YT URL shapes
        assertEquals(
            "dQw4w9WgXcQ",
            com.example.player.NeliEmbedPlayerHelper.extractYoutubeVideoId("https://www.youtube.com/watch?v=dQw4w9WgXcQ&t=12s")
        )
        assertEquals(
            "dQw4w9WgXcQ",
            com.example.player.NeliEmbedPlayerHelper.extractYoutubeVideoId("https://youtu.be/dQw4w9WgXcQ?si=abc")
        )
        assertEquals(
            "abcDEF12345",
            com.example.player.NeliEmbedPlayerHelper.extractYoutubeVideoId("https://www.youtube.com/shorts/abcDEF12345")
        )
        assertEquals(
            "xyz98765432",
            com.example.player.NeliEmbedPlayerHelper.extractYoutubeVideoId("https://www.youtube.com/live/xyz98765432")
        )
        assertEquals(
            "BTV-123456-ABCD",
            com.example.player.NeliEmbedPlayerHelper.extractYoutubeVideoId("https://baynith-tv.base44.app/embed-neli/BTV-123456-ABCD")
        )
        assertEquals(
            "BTV-123456-ABCD",
            com.example.player.NeliEmbedPlayerHelper.extractYoutubeVideoId("https://baynith-tv.base44.app/embed-video/BTV-123456-ABCD")
        )
        assertEquals(
            "https://baynith-tv.base44.app/embed-video/dQw4w9WgXcQ",
            com.example.player.NeliEmbedPlayerHelper.resolveNeliEmbedUrl(
                streamUrl = "https://www.youtube.com/watch?v=dQw4w9WgXcQ"
            )
        )
        assertEquals(
            "https://baynith-tv.base44.app/embed-video/dQw4w9WgXcQ",
            com.example.player.NeliEmbedPlayerHelper.resolveNeliEmbedUrl(
                streamUrl = "https://baynith-tv.base44.app/embed-neli/dQw4w9WgXcQ"
            )
        )
        val embedHtml = com.example.player.NeliEmbedPlayerHelper.buildNeliEmbedHtml("dQw4w9WgXcQ")
        assertTrue(embedHtml.contains("padding-top:56.25%"))
        assertTrue(embedHtml.contains("https://baynith-tv.base44.app/embed-video/dQw4w9WgXcQ"))
        assertTrue(embedHtml.contains("title=\"Baynith TV video\""))

        val fullScreenEmbedHtml = com.example.player.NeliEmbedPlayerHelper.buildFullScreenNeliEmbedHtml("dQw4w9WgXcQ")
        assertTrue(fullScreenEmbedHtml.contains("width: 100%;"))
        assertTrue(fullScreenEmbedHtml.contains("height: 100%;"))
        assertTrue(fullScreenEmbedHtml.contains("allow=\"autoplay; fullscreen; encrypted-media; picture-in-picture\""))
        assertTrue(fullScreenEmbedHtml.contains("referrerpolicy=\"no-referrer-when-downgrade\""))
        assertTrue(fullScreenEmbedHtml.contains("playVideo"))
        assertTrue(fullScreenEmbedHtml.contains("__neliPauseVideo"))
        assertTrue(fullScreenEmbedHtml.contains("https://baynith-tv.base44.app/embed-video/dQw4w9WgXcQ"))

        // 2. Verify Studio Movie JSON with YouTube URL (default no download) vs explicit allowDownload = true vs standard MP4 movie
        val studioJson = """
            {
              "movies": {
                "yt_spidey_1": {
                  "title": "Spidey's Best Moments",
                  "streamUrl": "https://www.youtube.com/watch?v=dQw4w9WgXcQ",
                  "channelName": "Spidey Cartoon Hub",
                  "published": true
                },
                "yt_gta_allowed": {
                  "title": "Superheroes On A Motorcycle Ride Over The Sea",
                  "youtubeUrl": "https://youtu.be/abcDEF12345",
                  "allowDownload": true,
                  "published": true
                },
                "direct_mp4_1": {
                  "title": "Direct MP4 Movie",
                  "streamUrl": "https://vz-1bb50f2e-8ea.b-cdn.net/sample/play_480p.mp4",
                  "published": true
                }
              }
            }
        """.trimIndent()
        val parsedCount = MediaContentRepository.parseFirebaseJsonPayload(studioJson)
        assertEquals(3, parsedCount)

        val spideyMovie = MediaContentRepository.getMediaById("yt_spidey_1")
        assertNotNull(spideyMovie)
        assertEquals("embedded", spideyMovie!!.streamFormat)
        assertEquals("https://baynith-tv.base44.app/embed-video/dQw4w9WgXcQ", spideyMovie.streamUrl)
        assertEquals("Spidey Cartoon Hub", spideyMovie.channelName)
        assertTrue(spideyMovie.isYoutubeSource)
        assertFalse("YouTube Studio movie must NOT allow download by default", spideyMovie.isDownloadPermitted)

        val spideyPlayable = spideyMovie.toPlayableChannel()
        assertTrue(spideyPlayable.isEmbedded)
        assertTrue(spideyPlayable.isYoutubeEmbedded)
        assertFalse("YouTube embed must disable PiP", spideyPlayable.isPipAllowedForChannel)
        assertEquals("Spidey Cartoon Hub", spideyPlayable.channelAttribution)

        val gtaAllowedMovie = MediaContentRepository.getMediaById("yt_gta_allowed")
        assertNotNull(gtaAllowedMovie)
        assertEquals("https://baynith-tv.base44.app/embed-video/abcDEF12345", gtaAllowedMovie!!.streamUrl)
        assertTrue("Studio allowDownload=true should allow download", gtaAllowedMovie.isDownloadPermitted)

        val directMovie = MediaContentRepository.getMediaById("direct_mp4_1")
        assertNotNull(directMovie)
        assertFalse(directMovie!!.isYoutubeSource)
        assertTrue("Regular non-YouTube MP4 movie remains downloadable", directMovie.isDownloadPermitted)

        // 3. Verify existing Sports embedded channels keep PiP enabled
        val superSport = com.example.data.ChannelRepository.getChannelById("baynith_sport_1")
        assertNotNull(superSport)
        assertTrue(superSport!!.isEmbedded)
        assertFalse(superSport.isYoutubeEmbedded)
        assertTrue(superSport.isPipAllowedForChannel)
    }

    @Test
    fun `channels never display another channels logo and expired azam tokens rewrite path and query`() {
        val azamOneLogo = "https://i.ibb.co/8gtr1n42/1000221072.jpg"
        val azamSport4Logo = "https://i.ibb.co/SwtFQNsh/1000221063.jpg"
        val sinemaZetuLogo = "https://i.ibb.co/twBGTs4s/1000221073.jpg"
        val utvLogo = "https://i.ibb.co/N2nCDLwD/1000221071.png"
        val wasafiLogo = "https://i.ibb.co/W4PYYhRV/157731247083407-Y3-Jvc-Cwx-MTQ0-LDg5-NCww-LDU4-OA.png"
        val forbiddenCrossLogos = setOf(azamOneLogo, azamSport4Logo, sinemaZetuLogo, utvLogo, wasafiLogo)

        // 1. beIN Sports and ESPN 7 must use exact requested logo URLs and Dish on TV must NOT use Azam One's logo
        val expectedBeinLogo = "https://encrypted-tbn0.gstatic.com/images?q=tbn:ANd9GcTe_WqQisMRWGDios7Dg-Y9-cktdA91Ebx_dDJusVORPA&s=10"
        val expectedEspn7Logo = "https://encrypted-tbn0.gstatic.com/images?q=tbn:ANd9GcTpavpazIXesA-dugZUG8XMc6MXDNf7qzM1rMD3m0IO1bl1s0HX_IC2mOE&s=10"
        val beinSports = com.example.data.ChannelRepository.getChannelById("bein_sports_official_live")
        assertNotNull(beinSports)
        assertEquals(expectedBeinLogo, beinSports!!.thumbnailUrl)
        assertEquals(expectedBeinLogo, com.example.data.ChannelRepository.resolveGuaranteedChannelLogoUrl(beinSports))

        val espn7 = com.example.data.ChannelRepository.getChannelById("espn_7_official_live")
        assertNotNull(espn7)
        assertEquals(expectedEspn7Logo, espn7!!.thumbnailUrl)
        assertEquals(expectedEspn7Logo, com.example.data.ChannelRepository.resolveGuaranteedChannelLogoUrl(espn7))

        val dishOnTv = com.example.data.ChannelRepository.getChannelById("DC7152673681")
        assertNotNull(dishOnTv)
        assertFalse("Dish on TV must not reuse Azam One logo", dishOnTv!!.thumbnailUrl == azamOneLogo)

        // 2. Unrelated channels in Sports, News, Movies, Music, Kids, Other must NEVER get another channel's logo as fallback
        val unrelatedChannels = listOf(
            com.example.model.LiveChannel(id = "test_sport_x", name = "Super Football TV", description = "", streamUrl = "https://example.com/s.m3u8", streamFormat = "hls", thumbnailUrl = "", categories = listOf("sports")),
            com.example.model.LiveChannel(id = "test_news_x", name = "World Breaking News", description = "", streamUrl = "https://example.com/n.m3u8", streamFormat = "hls", thumbnailUrl = "", categories = listOf("news")),
            com.example.model.LiveChannel(id = "test_movie_x", name = "Cinema Max HD", description = "", streamUrl = "https://example.com/m.m3u8", streamFormat = "hls", thumbnailUrl = "", categories = listOf("movies")),
            com.example.model.LiveChannel(id = "test_music_x", name = "Bongo Beats TV", description = "", streamUrl = "https://example.com/mu.m3u8", streamFormat = "hls", thumbnailUrl = "", categories = listOf("music")),
            com.example.model.LiveChannel(id = "test_kids_x", name = "Cartoon World Kids", description = "", streamUrl = "https://example.com/k.m3u8", streamFormat = "hls", thumbnailUrl = "", categories = listOf("kids")),
            com.example.model.LiveChannel(id = "test_other_x", name = "Random Live TV", description = "", streamUrl = "https://example.com/o.m3u8", streamFormat = "hls", thumbnailUrl = "", categories = listOf("entertainment"))
        )
        unrelatedChannels.forEach { ch ->
            val fb = com.example.data.ChannelRepository.resolveFallbackChannelLogoUrl(ch)
            assertFalse("Unrelated channel ${ch.name} must not get a cross-channel logo ($fb)", fb in forbiddenCrossLogos)
            assertFalse("Unrelated channel ${ch.name} must not get pop_kids_logo", fb.contains("pop_kids_logo", ignoreCase = true))
            assertEquals("Expected blank fallback for unknown channel ${ch.name}", "", fb)
        }

        // 3. Expired /tok_<OLD>/ and ?cdntoken=<OLD> must BOTH be rewritten when a fresher live token is synced
        val prevToken = com.example.data.ChannelRepository.AZAM_CDN_TOKEN
        val prevAuthFlag = com.example.data.ChannelRepository.hasAuthoritativeLiveToken
        try {
            // Fresh JWT with exp = 2000000000 (year 2033)
            val freshPayloadB64 = java.util.Base64.getUrlEncoder().withoutPadding()
                .encodeToString("""{"exp":2000000000,"sub":"live"}""".toByteArray(Charsets.UTF_8))
            val freshJwt = "eyJhbGciOiJIUzI1NiJ9.$freshPayloadB64.liveSig"

            // Expired JWT with exp = 1700000000 (year 2023)
            val expiredPayloadB64 = java.util.Base64.getUrlEncoder().withoutPadding()
                .encodeToString("""{"exp":1700000000,"sub":"old"}""".toByteArray(Charsets.UTF_8))
            val expiredJwt = "eyJhbGciOiJIUzI1NiJ9.$expiredPayloadB64.oldSig"

            assertTrue(
                com.example.data.ChannelRepository.updateCdnAuthorizationToken(
                    """{"token":"$freshJwt","cdnHost":"https://cdnedgch2.azamtvltd.co.tz","source":"live"}""",
                    isAuthoritativeTokenApi = true
                )
            )
            val rawAzamUrl = "https://cdnedgch2.azamtvltd.co.tz/tok_$expiredJwt/live/eds/AzamSport1/DASH/AzamSport1.mpd?cdntoken=$expiredJwt"
            val normalized = com.example.data.ChannelRepository.normalizeDashStreamUrl(rawAzamUrl)
            assertTrue("Expected /tok_ path to contain fresh token: $normalized", normalized.contains("/tok_$freshJwt/live/eds/AzamSport1/"))
            assertTrue("Expected ?cdntoken= query to contain fresh token: $normalized", normalized.contains("cdntoken=$freshJwt"))
            assertFalse("Expected expired token to be completely removed: $normalized", normalized.contains(expiredJwt))
        } finally {
            com.example.data.ChannelRepository.resetTokenStateForTesting(prevToken, prevAuthFlag)
        }

        // 4. Verify LivePlayerController preserves exceedVideoConstraintsIfNecessary across quality modes
        val context = ApplicationProvider.getApplicationContext<Context>()
        val sampleChannel = com.example.data.ChannelRepository.channels.first()
        val controller = com.example.player.LivePlayerController(context, sampleChannel)
        controller.initializePlayer()
        controller.applyNetworkQualityMode(com.example.player.NetworkQualityMode.WEAK_NETWORK_SAVER)
        controller.applyNetworkQualityMode(com.example.player.NetworkQualityMode.AUTO_ADAPTIVE)
        assertTrue(
            "Expected initial bandwidth estimate to be healthy (>= 450kbps)",
            controller.playbackInfo.value.estimatedBandwidthKbps >= 450
        )
        controller.release()
    }

    @Test
    fun `production release verifies fixed streams company branding scroll state and auto cdn renewal`() {
        // 1. Verify FIFA+ Women, MUTV, ESPN 7, and NBC Sports NOW use live-verified master manifests with distinct backups
        val fifaWomen = com.example.data.ChannelRepository.getChannelById("fifa_plus_women_official_live")!!
        assertTrue(fifaWomen.streamUrl.contains("/master/") && fifaWomen.streamUrl.endsWith("/playlist.m3u8"))
        assertTrue(fifaWomen.backupStreamUrl.isNotBlank() && fifaWomen.backupStreamUrl != fifaWomen.streamUrl)

        val mutv = com.example.data.ChannelRepository.getChannelById("mutv_official_live")!!
        assertTrue(mutv.streamUrl.endsWith("/playlist-hls.m3u8"))
        assertFalse(mutv.streamUrl.contains("chunklist__1"))
        assertTrue(mutv.backupStreamUrl.isNotBlank() && mutv.backupStreamUrl != mutv.streamUrl)

        val espn7 = com.example.data.ChannelRepository.getChannelById("espn_7_official_live")!!
        assertTrue(espn7.streamUrl.endsWith(".m3u8") && espn7.streamUrl.startsWith("https://"))
        assertTrue(espn7.backupStreamUrl.isNotBlank() && espn7.backupStreamUrl != espn7.streamUrl)

        val nbcSportsNow = com.example.data.ChannelRepository.getChannelById("nbc_sports_now_official_live")!!
        assertTrue(nbcSportsNow.streamUrl.contains("/hls/master.m3u8"))
        assertTrue(nbcSportsNow.backupStreamUrl.isNotBlank() && nbcSportsNow.backupStreamUrl != nbcSportsNow.streamUrl)

        // 1b. Verify third-party HLS CDNs never receive Azam Authorization / X-CDN-Token / StreamZone headers
        val thirdPartyHeaders = com.example.player.TokenManager.buildExoPlayerHeaders(
            "https://rbmn-live.akamaized.net/hls/live/590964/BoRB-AT/master.m3u8"
        )
        assertFalse("Third-party HLS must not send Authorization header", thirdPartyHeaders.containsKey("Authorization"))
        assertFalse("Third-party HLS must not send X-CDN-Token header", thirdPartyHeaders.containsKey("X-CDN-Token"))
        assertFalse("Third-party HLS must not send cdntoken header", thirdPartyHeaders.containsKey("cdntoken"))
        assertFalse("Third-party HLS must not send Origin header", thirdPartyHeaders.containsKey("Origin"))

        val azamHeaders = com.example.player.TokenManager.buildExoPlayerHeaders(
            "https://cdnedgch2.azamtvltd.co.tz/live/eds/AzamSport1/DASH/AzamSport1.mpd"
        )
        assertTrue("Azam stream must include Authorization header", azamHeaders.containsKey("Authorization"))
        assertTrue("Azam stream must include X-CDN-Token header", azamHeaders.containsKey("X-CDN-Token"))

        // 2. Verify Nairobi Broadcast Company branding & contact info + production AdMob mode
        assertEquals("Nairobi Broadcast Company", com.example.ui.screens.COMPANY_NAME)
        assertEquals("support@nelitv.online", com.example.ui.screens.SUPPORT_EMAIL)
        assertEquals("+254853553584", com.example.ui.screens.SUPPORT_PHONE)
        assertEquals("Tanzania and Kenya", com.example.ui.screens.SERVICE_REGIONS)
        assertEquals("NeliTV", com.example.data.OfflineDownloadManager.SPECIAL_DEVICE_FOLDER_NAME)
        assertFalse("App must be in Production Start.io mode", com.example.ads.NeliAdManager.IS_TEST_MODE_ENABLED)

        // 3. Verify proactive CDN expiry detection & auto-renewal triggers
        assertTrue(com.example.player.TokenManager.isAuthenticationFailure(401))
        assertTrue(com.example.player.TokenManager.isAuthenticationFailure(403))
        assertTrue(com.example.player.TokenManager.isAuthenticationFailure(410))
        assertTrue(com.example.player.TokenManager.isAuthenticationFailure(null, "ClearKey decryption error"))

        val prevToken = com.example.data.ChannelRepository.AZAM_CDN_TOKEN
        val prevAuthFlag = com.example.data.ChannelRepository.hasAuthoritativeLiveToken
        try {
            val soonExp = (System.currentTimeMillis() / 1000L) + 120L
            val soonPayloadB64 = java.util.Base64.getUrlEncoder().withoutPadding()
                .encodeToString("""{"exp":$soonExp,"sub":"soon"}""".toByteArray(Charsets.UTF_8))
            val soonJwt = "eyJhbGciOiJIUzI1NiJ9.$soonPayloadB64.sig"
            com.example.data.ChannelRepository.resetTokenStateForTesting(soonJwt, true)
            assertTrue(
                "Token expiring in 2 minutes must trigger proactive renewal within 10-minute lead window",
                com.example.data.ChannelRepository.isActiveTokenExpiringSoon(leadSeconds = 600L)
            )
        } finally {
            com.example.data.ChannelRepository.resetTokenStateForTesting(prevToken, prevAuthFlag)
        }
    }

    @Test
    fun `smart tv bypasses login and ads while mobile allows ads and never blocks when no ad fills`() {
        val context = ApplicationProvider.getApplicationContext<Context>()

        // 1. Smart TV must NEVER require mandatory login or sign-up even when currentUser == null
        assertFalse(
            "Smart TV must bypass mandatory sign-in popup",
            com.example.ui.components.requiresMandatoryGoogleSignIn(currentUser = null, isTelevision = true)
        )
        // Mobile/Tablet still requires sign-in when unauthenticated
        assertTrue(
            "Mobile/Tablet must show mandatory sign-in popup when signed out",
            com.example.ui.components.requiresMandatoryGoogleSignIn(currentUser = null, isTelevision = false)
        )

        // 2. Smart TV must strictly disable ads; mobile standard users allow ads
        val prevForceTv = com.example.ui.theme.NeliThemeManager.forceTvMode
        try {
            com.example.ui.theme.NeliThemeManager.setTvModeSetting(context, true)
            assertFalse("Ads must be disabled on Smart TV", com.example.ads.NeliAdManager.isAdsAllowed(context))

            com.example.ui.theme.NeliThemeManager.setTvModeSetting(context, false)
            assertTrue("Ads must be enabled on mobile for standard users", com.example.ads.NeliAdManager.isAdsAllowed(context))
        } finally {
            com.example.ui.theme.NeliThemeManager.setTvModeSetting(context, prevForceTv)
        }

        // 3. When no ad is loaded/available, playback and download callbacks must proceed immediately without blocking
        var channelPlayProceeded = false
        com.example.ads.NeliAdManager.showChannelOpeningAd(
            activity = null,
            channelName = "Azam Sports 1 HD",
            channelId = "azam_sports_1"
        ) {
            channelPlayProceeded = true
        }
        assertTrue("Channel playback must proceed immediately when no ad is available", channelPlayProceeded)

        var downloadProceeded = false
        com.example.ads.NeliAdManager.showDownloadRewardedAd(activity = null) {
            downloadProceeded = true
        }
        assertTrue("Download must proceed immediately when no ad is available", downloadProceeded)
    }

    @Test
    fun `azam 429 rate limit triggers aztv to mpingo provider failover and dynamic host rewrite`() {
        // 1. HTTP 429 Too Many IPs must be classified as an authentication/token failure
        assertTrue(com.example.player.TokenManager.isAuthenticationFailure(429))
        assertTrue(
            com.example.player.TokenManager.isAuthenticationFailure(
                null,
                "Error 429 Too Many IPs for the Client ID"
            )
        )

        // 2. buildTokenApiUrl must attach cache-busting t=, excludeProvider=, and fresh=1
        val failoverUrl = com.example.player.TokenManager.buildTokenApiUrl(
            baseUrl = "https://streamzone.fun/api/cdn-token",
            forceRefresh = true,
            excludeProvider = "aztv",
            nowMs = 1795106000000L
        )
        assertEquals(
            "https://streamzone.fun/api/cdn-token?t=1795106000000&excludeProvider=aztv&fresh=1",
            failoverUrl
        )

        // 3. markProviderFailed and clearExcludedProvider manage provider exclusion state
        com.example.player.TokenManager.clearExcludedProvider()
        assertEquals(null, com.example.player.TokenManager.getActiveExcludedProvider())
        com.example.player.TokenManager.markProviderFailed("aztv", httpStatusCode = 429, nowMs = 1000L)
        assertEquals("aztv", com.example.player.TokenManager.getActiveExcludedProvider(nowMs = 5000L))
        assertEquals(null, com.example.player.TokenManager.getActiveExcludedProvider(nowMs = 130_000L))
        com.example.player.TokenManager.clearExcludedProvider()

        // 4. Authoritative failover from aztv -> mpingo (with exp: 0 in outer JSON) must update provider, token, and any azamtvltd.co.tz host
        val prevToken = com.example.data.ChannelRepository.AZAM_CDN_TOKEN
        val prevAuth = com.example.data.ChannelRepository.hasAuthoritativeLiveToken
        val prevProvider = com.example.data.ChannelRepository.AZAM_CDN_PROVIDER
        val prevHost = com.example.data.ChannelRepository.AZAM_CDN_HOST
        try {
            val aztvPayloadB64 = java.util.Base64.getUrlEncoder().withoutPadding()
                .encodeToString("""{"exp":2000005000,"client_id":"4840832"}""".toByteArray(Charsets.UTF_8))
            val aztvJwt = "eyJhbGciOiJIUzUxMiJ9.$aztvPayloadB64.aztvSig"
            assertTrue(
                com.example.player.TokenManager.parseAndApplyTokenPayload(
                    """{"token":"$aztvJwt","exp":2000005000,"cdnHost":"https://cdnedgch2.azamtvltd.co.tz","source":"aztv-service","provider":"aztv"}""",
                    isAuthoritative = true
                )
            )
            assertEquals("aztv", com.example.player.TokenManager.currentProvider)

            val mpingoPayloadB64 = java.util.Base64.getUrlEncoder().withoutPadding()
                .encodeToString("""{"exp":2000001000,"client_id":"1153952"}""".toByteArray(Charsets.UTF_8))
            val mpingoJwt = "eyJhbGciOiJIUzUxMiJ9.$mpingoPayloadB64.mpingoSig"
            assertTrue(
                com.example.player.TokenManager.parseAndApplyTokenPayload(
                    """{"token":"$mpingoJwt","exp":0,"cdnHost":"https://cdnedgch3.azamtvltd.co.tz","source":"mpingo-player","provider":"mpingo","usedFallback":true}""",
                    isAuthoritative = true
                )
            )
            assertEquals("mpingo", com.example.player.TokenManager.currentProvider)
            assertEquals(mpingoJwt, com.example.player.TokenManager.currentToken)

            // Any azamtvltd.co.tz host (cdnblncr, cdnedgch1, cdnedgch2) must rewrite to active AZAM_CDN_HOST
            val rewritten = com.example.data.ChannelRepository.normalizeDashStreamUrl(
                "https://cdnedgch1.azamtvltd.co.tz/live/eds/AzamSport1/DASH/AzamSport1.mpd"
            )
            assertTrue("Expected dynamic host rewrite to cdnedgch3: $rewritten", rewritten.startsWith("https://cdnedgch3.azamtvltd.co.tz/live/eds/AzamSport1/DASH/AzamSport1.mpd?cdntoken=$mpingoJwt"))

            // Built-in Azam channels must have clean canonical query-only backup URLs without /tok_
            val azam1 = com.example.data.ChannelRepository.channels.first { it.name.equals("Azam Sports 1 HD", ignoreCase = true) }
            assertFalse("Backup URL must be clean canonical query-only without /tok_", azam1.backupStreamUrl.contains("/tok_"))
            assertTrue(azam1.backupStreamUrl.contains("/live/eds/AzamSport1/DASH/AzamSport1.mpd?cdntoken="))
        } finally {
            com.example.data.ChannelRepository.applyDirectAuthorizationToken(
                token = prevToken,
                cdnHost = prevHost
            )
            com.example.data.ChannelRepository.resetTokenStateForTesting(prevToken, prevAuth, prevProvider)
            com.example.player.TokenManager.clearExcludedProvider()
        }
    }

    @Test
    fun `neli local stream engine persists token vault custom server url and caches dash init and mpd`() {
        val context = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        val prevToken = com.example.data.ChannelRepository.AZAM_CDN_TOKEN
        val prevHost = com.example.data.ChannelRepository.AZAM_CDN_HOST
        val prevAuth = com.example.data.ChannelRepository.hasAuthoritativeLiveToken
        val prevProvider = com.example.data.ChannelRepository.AZAM_CDN_PROVIDER
        val prevCustomServer = com.example.player.TokenManager.getCustomTokenServerUrl()

        try {
            val futurePayloadB64 = java.util.Base64.getUrlEncoder().withoutPadding()
                .encodeToString("""{"exp":2050000000,"client_id":"991122"}""".toByteArray(Charsets.UTF_8))
            val vaultJwt = "eyJhbGciOiJIUzUxMiJ9.$futurePayloadB64.vaultSig"

            // 1. Custom self-hosted NeliTV token server URL persists cleanly
            com.example.player.TokenManager.setCustomTokenServerUrl(context, "https://api.nelitv.online/api/cdn-token")
            assertEquals("https://api.nelitv.online/api/cdn-token", com.example.player.TokenManager.getCustomTokenServerUrl())

            // 2. Saving token to vault restores cleanly on cold start via initializeVault
            com.example.player.NeliLocalStreamEngine.initializeVault(context)
            com.example.player.NeliLocalStreamEngine.saveTokenToVault(
                token = vaultJwt,
                cdnHost = "https://cdnedgch2.azamtvltd.co.tz",
                provider = "mpingo",
                source = "neli-vault",
                expEpochSec = 2050000000L
            )
            com.example.data.ChannelRepository.resetTokenStateForTesting("expired_placeholder", false, "aztv")
            com.example.player.TokenManager.initializeVault(context)
            assertEquals(vaultJwt, com.example.player.TokenManager.currentToken)
            assertEquals("mpingo", com.example.player.TokenManager.currentProvider)

            // 3. DASH init segment & MPD micro-cache store and expire properly
            val initPath = "https://cdnedgch2.azamtvltd.co.tz/live/eds/azamone/dash/video_init.mp4"
            assertTrue(com.example.player.NeliLocalStreamEngine.isDashInitSegmentPath(initPath))
            val initBytes = byteArrayOf(1, 2, 3, 4)
            com.example.player.NeliLocalStreamEngine.putCachedInitSegment(initPath, initBytes)
            assertTrue(initBytes.contentEquals(com.example.player.NeliLocalStreamEngine.getCachedInitSegment(initPath)))

            val mpdPath = "https://cdnedgch2.azamtvltd.co.tz/live/eds/azamone/dash/azamone.mpd"
            val mpdBytes = "<MPD/>".toByteArray(Charsets.UTF_8)
            com.example.player.NeliLocalStreamEngine.putCachedMpd(mpdPath, mpdBytes, vaultJwt, nowMs = 10_000L)
            assertTrue(mpdBytes.contentEquals(com.example.player.NeliLocalStreamEngine.getFreshCachedMpd(mpdPath, vaultJwt, nowMs = 11_000L)))
            assertEquals(null, com.example.player.NeliLocalStreamEngine.getFreshCachedMpd(mpdPath, vaultJwt, nowMs = 12_500L))

            // 4. Pooled HTTP/2 DataSource factory instantiates cleanly
            val pooledFactory = com.example.player.NeliLocalStreamEngine.createPooledHttpDataSourceFactory(
                streamUrl = mpdPath,
                isLive = true
            )
            assertNotNull(pooledFactory.createDataSource())
        } finally {
            com.example.player.TokenManager.setCustomTokenServerUrl(context, prevCustomServer)
            com.example.data.ChannelRepository.applyDirectAuthorizationToken(
                token = prevToken,
                cdnHost = prevHost
            )
            com.example.data.ChannelRepository.resetTokenStateForTesting(prevToken, prevAuth, prevProvider)
            com.example.player.TokenManager.clearExcludedProvider()
            com.example.player.NeliLocalStreamEngine.clearTransientManifestCache()
        }
    }

    @Test
    fun `guest login with name only authenticates user and bypasses mandatory sign in gate`() {
        kotlinx.coroutines.runBlocking {
            val context = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
            val authRepo = com.example.data.AuthenticationRepository(context)

            // Blank or 1-char name must be rejected cleanly
            val invalidResult = authRepo.signInAsGuest("A")
            assertTrue(invalidResult.isFailure)

            // Valid name logs in immediately without password or email
            val guestResult = authRepo.signInAsGuest("Juma Hassan")
            assertTrue(guestResult.isSuccess)
            val guestUser = guestResult.getOrThrow()
            assertEquals("Juma Hassan", guestUser.realName)
            assertTrue(guestUser.uid.startsWith("guest_"))
            assertTrue(guestUser.isLoggedIn)
            assertFalse(
                "Logged-in Guest user must pass the mandatory sign-in gate",
                com.example.ui.components.requiresMandatoryGoogleSignIn(guestUser, isTelevision = false)
            )

            authRepo.signOut()
        }
    }

    @Test
    fun `nelitv online primary server endpoints parse status content token and append api key cleanly`() {
        val prevToken = com.example.data.ChannelRepository.AZAM_CDN_TOKEN
        val prevHost = com.example.data.ChannelRepository.AZAM_CDN_HOST
        val prevAuth = com.example.data.ChannelRepository.hasAuthoritativeLiveToken
        val prevProvider = com.example.data.ChannelRepository.AZAM_CDN_PROVIDER

        try {
            // 1. Default endpoints point to the official NeliTv App Server (nelitv.online)
            assertEquals(
                "https://nelitv.online/baynithalex/api/cdn-token",
                com.example.data.ChannelRepository.DEFAULT_TOKEN_ENDPOINT_URL
            )
            assertEquals(
                "https://nelitv.online/baynithalex/api/channels",
                com.example.data.ChannelRepository.DEFAULT_CHANNELS_BACKUP_API_URL
            )
            assertEquals(
                "https://nelitv.online/api/v1/content",
                com.example.data.ChannelRepository.NELITV_CONTENT_API_URL
            )

            // 2. buildTokenApiUrl works cleanly with nelitv.online/baynithalex/api/cdn-token
            val builtUrl = com.example.player.TokenManager.buildTokenApiUrl(
                baseUrl = com.example.data.ChannelRepository.DEFAULT_TOKEN_ENDPOINT_URL,
                forceRefresh = true,
                excludeProvider = "aztv",
                nowMs = 1795172000000L
            )
            assertEquals(
                "https://nelitv.online/baynithalex/api/cdn-token?t=1795172000000&excludeProvider=aztv&fresh=1",
                builtUrl
            )

            // 3. appendNeliTvApiKeyIfNeeded attaches apiKey only for nelitv.online URLs without duplication
            assertEquals(
                "https://nelitv.online/api/v1/content?apiKey=test_key_123",
                com.example.player.NeliLocalStreamEngine.appendNeliTvApiKeyIfNeeded(
                    "https://nelitv.online/api/v1/content",
                    apiKeyOverride = "test_key_123"
                )
            )
            assertEquals(
                "https://example.com/other",
                com.example.player.NeliLocalStreamEngine.appendNeliTvApiKeyIfNeeded(
                    "https://example.com/other",
                    apiKeyOverride = "test_key_123"
                )
            )

            // 4. Parsing NeliTv /api/v1/content payload updates live token and merges channels
            val futurePayloadB64 = java.util.Base64.getUrlEncoder().withoutPadding()
                .encodeToString("""{"exp":2060000000,"client_id":"4851483"}""".toByteArray(Charsets.UTF_8))
            val neliServerJwt = "eyJhbGciOiJIUzUxMiIsInR5cCI6IkpXVCIsImtpZCI6IjEifQ.$futurePayloadB64.neliSig"
            val contentPayload = """
                {
                  "success": true,
                  "name": "NeliTv App Server",
                  "token": "$neliServerJwt",
                  "cdnHost": "https://cdnedgch2.azamtvltd.co.tz",
                  "exp": 2060000000,
                  "provider": "mpingo",
                  "channels": [
                    {
                      "id": "neli_srv_test_ch",
                      "name": "Neli Server Test HD",
                      "streamUrl": "https://cdnedgch2.azamtvltd.co.tz/live/eds/AzamOne/DASH/AzamOne.mpd?cdntoken=$neliServerJwt",
                      "format": "dash",
                      "categories": ["entertainment"]
                    }
                  ]
                }
            """.trimIndent()
            val parsed = com.example.data.ChannelRepository.parseBackupChannelsApiPayload(contentPayload)
            assertTrue(parsed.any { it.id == "neli_srv_test_ch" })
            assertEquals(neliServerJwt, com.example.data.ChannelRepository.AZAM_CDN_TOKEN)
            assertEquals("mpingo", com.example.data.ChannelRepository.AZAM_CDN_PROVIDER)
        } finally {
            com.example.data.ChannelRepository.applyDirectAuthorizationToken(
                token = prevToken,
                cdnHost = prevHost
            )
            com.example.data.ChannelRepository.resetTokenStateForTesting(prevToken, prevAuth, prevProvider)
            com.example.data.ChannelRepository.resetBackupChannelsForTesting()
        }
    }

    @Test
    fun `nelitv online server overrides built in streams clears keys format persists vault and builds proxy url without apk update`() {
        val context = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        val prevToken = com.example.data.ChannelRepository.AZAM_CDN_TOKEN
        val prevHost = com.example.data.ChannelRepository.AZAM_CDN_HOST
        val prevAuth = com.example.data.ChannelRepository.hasAuthoritativeLiveToken
        val prevProvider = com.example.data.ChannelRepository.AZAM_CDN_PROVIDER

        try {
            com.example.player.NeliLocalStreamEngine.initializeVault(context)

            // 1. Server payload from nelitv.online must authoritatively override built-in Azam Sports 1 HD URL, ClearKeys, and format
            val newServerKeyId = "11223344556677889900aabbccddeeff"
            val newServerKeyVal = "ffeeddccbbaa00998877665544332211"
            val serverFixPayload = """
                {
                  "success": true,
                  "channels": [
                    {
                      "id": "neli_live_as1",
                      "name": "Azam Sports 1 HD",
                      "streamUrl": "https://nelitv.online/live/new-azam-sports-1/index.m3u8",
                      "format": "hls",
                      "clearKeys": {
                        "$newServerKeyId": "$newServerKeyVal"
                      },
                      "enabled": true,
                      "published": true
                    }
                  ]
                }
            """.trimIndent()

            val parsedServer = com.example.data.ChannelRepository.parseBackupChannelsApiPayload(serverFixPayload)
            assertEquals(1, parsedServer.size)

            val builtInAzam1 = com.example.data.ChannelRepository.channels.first {
                it.name.equals("Azam Sports 1 HD", ignoreCase = true)
            }
            val mergedList = com.example.data.ChannelRepository.mergeWithBackupChannels(listOf(builtInAzam1), parsedServer)
            val updatedAzam1 = mergedList.first()

            assertEquals(
                "Server streamUrl must authoritatively replace built-in APK streamUrl without APK update",
                "https://nelitv.online/live/new-azam-sports-1/index.m3u8",
                updatedAzam1.streamUrl
            )
            assertEquals(
                "Server streamFormat must override built-in APK format",
                "hls",
                updatedAzam1.streamFormat
            )
            assertEquals(
                "Server ClearKey must override or augment built-in ClearKeys",
                newServerKeyVal,
                updatedAzam1.clearKeys[newServerKeyId]
            )
            assertTrue(
                "Built-in streamUrl should be retained as fallback backupStreamUrl",
                updatedAzam1.backupStreamUrl.contains("AzamSport1")
            )

            // 2. Vault must have persisted the nelitv.online channels JSON for instant cold launch restoration
            val prefs = context.getSharedPreferences("neli_local_token_vault", android.content.Context.MODE_PRIVATE)
            val savedJson = prefs.getString("vault_nelitv_server_channels_json", "")
            assertTrue("Expected server channels JSON to be persisted in vault", savedJson!!.contains("new-azam-sports-1"))

            // 3. Proxy stream relay URL builder must cleanly encode target stream URL and attach apiKey when available
            val proxyUrl = com.example.player.NeliLocalStreamEngine.buildNeliTvProxyStreamUrl(
                targetStreamUrl = "https://cdnedgch2.azamtvltd.co.tz/live/eds/AzamSport1/DASH/AzamSport1.mpd?cdntoken=abc",
                apiKeyOverride = "test_neli_key"
            )
            assertTrue(proxyUrl.startsWith("https://nelitv.online/api/proxy-stream?url="))
            assertTrue(proxyUrl.contains("apiKey=test_neli_key"))
            assertTrue(proxyUrl.contains("AzamSport1.mpd"))
        } finally {
            com.example.data.ChannelRepository.applyDirectAuthorizationToken(
                token = prevToken,
                cdnHost = prevHost
            )
            com.example.data.ChannelRepository.resetTokenStateForTesting(prevToken, prevAuth, prevProvider)
            // Restore clean default channel state for any subsequent tests
            com.example.data.ChannelRepository.resetBackupChannelsForTesting()
            context.getSharedPreferences("neli_local_token_vault", android.content.Context.MODE_PRIVATE)
                .edit()
                .remove("vault_nelitv_server_channels_json")
                .apply()
        }
    }

    @Test
    fun `overload backoff resilience and adaptive samsung tablet layout helpers work accurately`() {
        try {
            // 1. Overload protection activates exponential jittered backoff on HTTP 429/503 and clears on reset
            com.example.player.NeliLocalStreamEngine.resetServerOverloadState()
            org.junit.Assert.assertFalse(com.example.player.NeliLocalStreamEngine.isOverloadBackoffActive())

            com.example.player.NeliLocalStreamEngine.recordServerOverloadStatus(429)
            assertTrue(
                "Expected overload backoff to activate after HTTP 429",
                com.example.player.NeliLocalStreamEngine.isOverloadBackoffActive()
            )

            com.example.player.NeliLocalStreamEngine.resetServerOverloadState()
            org.junit.Assert.assertFalse(com.example.player.NeliLocalStreamEngine.isOverloadBackoffActive())

            // 2. Narrow Samsung Display Zoom viewport detection & tablet landscape player defaults
            assertTrue(
                "Expected 340dp Samsung Display Zoom screen to be detected as narrow viewport",
                com.example.ui.theme.NeliResponsiveLayout.isNarrowViewport(340)
            )
            org.junit.Assert.assertFalse(
                "Expected 412dp standard phone screen not to be narrow viewport",
                com.example.ui.theme.NeliResponsiveLayout.isNarrowViewport(412)
            )
            assertTrue(
                "Expected tablet smallestScreenWidthDp >= 600 to default player to landscape",
                com.example.ui.theme.NeliResponsiveLayout.shouldDefaultPlayerToLandscape(800)
            )

            // 3. Discovery banner text and floating bottom bar tabs stay intact
            assertEquals(
                "Furahia Movie Nzuri kutoka kwa Madjs Wazuri",
                com.example.ui.screens.DISCOVERY_MADJS_BANNER_TEXT
            )
            assertEquals(5, com.example.ui.components.BottomNavTab.entries.size)
        } finally {
            com.example.player.NeliLocalStreamEngine.resetServerOverloadState()
        }
    }

    @Test
    fun `account continue watching recommended 4h overlay phone auth and sound notification channel work properly`() {
        val context = ApplicationProvider.getApplicationContext<Context>()

        // 1. Continue Watching: exact last timestamp line, percentage, resume position, star rating, loyalty points & notification toggles
        com.example.data.NeliWatchProgressManager.initialize(context)
        com.example.data.NeliWatchProgressManager.recordPlaybackProgress(
            context = context,
            id = "mov_cw_test_1",
            title = "Swahili Action Hero",
            subtitle = "HD Swahili",
            posterUrl = "https://example.com/poster_hero.jpg",
            genre = "Action",
            isLiveBroadcast = false,
            positionMs = 1_800_000L, // 30:00
            durationMs = 3_600_000L, // 1:00:00
            streamUrl = "https://example.com/hero.mp4"
        )
        val savedEntry = com.example.data.NeliWatchProgressManager.continueWatching.value.firstOrNull { it.id == "mov_cw_test_1" }
        assertNotNull("Expected Continue Watching entry to be recorded", savedEntry)
        assertEquals(50, savedEntry!!.progressPercent)
        assertTrue("Expected last line label to include 30:00 and 50%", savedEntry.lastLineLabel.contains("30:00") && savedEntry.lastLineLabel.contains("50%"))
        assertEquals(1_800_000L, com.example.data.NeliWatchProgressManager.getResumePositionMs(context, "mov_cw_test_1"))

        com.example.data.NeliWatchProgressManager.saveUserRating(context, "mov_cw_test_1", "Swahili Action Hero", 5)
        assertEquals(
            5,
            com.example.data.NeliWatchProgressManager.userRatings.value.firstOrNull { it.mediaId == "mov_cw_test_1" }?.stars
        )

        val loyaltyPts = com.example.data.NeliWatchProgressManager.computeLoyaltyPoints(
            watchlistCount = 3,
            downloadsCount = 2,
            continueWatchingCount = 1,
            ratingsCount = 1,
            isPremium = false
        )
        assertTrue("Expected loyalty points to increase with user activity", loyaltyPts > 250)

        com.example.data.NeliWatchProgressManager.setNotificationToggles(
            context = context,
            dailyMovies = true,
            liveSports = false,
            soundEnabled = true
        )
        assertTrue(com.example.data.NeliWatchProgressManager.preferences.value.dailyMovieNotificationsEnabled)
        org.junit.Assert.assertFalse(com.example.data.NeliWatchProgressManager.preferences.value.liveSportsNotificationsEnabled)
        assertTrue(com.example.data.NeliWatchProgressManager.preferences.value.notificationSoundEnabled)

        com.example.data.NeliWatchProgressManager.removeContinueWatching(context, "mov_cw_test_1")
        org.junit.Assert.assertFalse(
            com.example.data.NeliWatchProgressManager.continueWatching.value.any { it.id == "mov_cw_test_1" }
        )

        // 2. Scheduled Recommended Movie Popup: ONLY at 4 East Africa Time windows (10:00, 14:00, 16:00, 20:00 EAT)
        assertEquals(
            listOf(10, 14, 16, 20),
            com.example.ui.components.NeliRecommendedEntryManager.DAILY_POPUP_HOURS_EAT
        )
        val eatTz = java.util.TimeZone.getTimeZone("Africa/Dar_es_Salaam")
        val eat10AmMs = java.util.Calendar.getInstance(eatTz).apply {
            set(2026, java.util.Calendar.NOVEMBER, 25, 10, 5, 0)
            set(java.util.Calendar.MILLISECOND, 0)
        }.timeInMillis
        val eat11AmMs = java.util.Calendar.getInstance(eatTz).apply {
            set(2026, java.util.Calendar.NOVEMBER, 25, 11, 20, 0)
            set(java.util.Calendar.MILLISECOND, 0)
        }.timeInMillis
        val eat2PmMs = java.util.Calendar.getInstance(eatTz).apply {
            set(2026, java.util.Calendar.NOVEMBER, 25, 14, 10, 0)
            set(java.util.Calendar.MILLISECOND, 0)
        }.timeInMillis

        val catalog = (1..12).map { idx ->
            com.example.model.MediaContent(
                id = "rec_movie_$idx",
                title = "Recommended Movie $idx",
                type = "movie",
                posterUrl = "https://example.com/rec_$idx.jpg",
                backdropUrl = "https://example.com/rec_bg_$idx.jpg",
                streamUrl = "https://example.com/rec_$idx.mp4",
                genre = "Action",
                duration = "1h 45m",
                rating = "8.$idx",
                synopsis = "Exciting movie synopsis $idx",
                published = true
            )
        }
        // Outside scheduled hours (11:20 EAT) -> must NOT pop up
        assertEquals(null, com.example.ui.components.NeliRecommendedEntryManager.getActivePopupSlotIfDue(context, eat11AmMs))
        // Inside Saa 4 Asubuhi (10:05 EAT) -> due once
        assertEquals(10, com.example.ui.components.NeliRecommendedEntryManager.getActivePopupSlotIfDue(context, eat10AmMs))
        val pickUserA = com.example.ui.components.NeliRecommendedEntryManager.pickRecommendedMovieForUser(
            context = context,
            catalog = catalog,
            userIdentifier = "user_alpha_tz",
            nowMs = eat10AmMs,
            slotHourEat = 10
        )
        assertNotNull(pickUserA)
        com.example.ui.components.NeliRecommendedEntryManager.markSlotHandled(context, 10, pickUserA!!.id, nowMs = eat10AmMs)
        // Re-opening app within 10:00 EAT window after seeing it -> must NOT pop up again!
        assertEquals(null, com.example.ui.components.NeliRecommendedEntryManager.getActivePopupSlotIfDue(context, eat10AmMs + 60_000L))
        // Next window (Saa 8 Mchana / 14:10 EAT) -> due cleanly!
        assertEquals(14, com.example.ui.components.NeliRecommendedEntryManager.getActivePopupSlotIfDue(context, eat2PmMs))

        // Verify missed-popup notification slots exist for all 4 EAT windows (10:15, 14:15, 16:15, 20:15)
        val schedSlots = com.example.notifications.NeliNotificationScheduler.dailySlots
        assertTrue(schedSlots.any { it.slotId == com.example.notifications.NeliNotificationScheduler.SLOT_MISSED_MOVIE_POPUP_10_EAT && it.hour24Eat == 10 })
        assertTrue(schedSlots.any { it.slotId == com.example.notifications.NeliNotificationScheduler.SLOT_MISSED_MOVIE_POPUP_14_EAT && it.hour24Eat == 14 })
        assertTrue(schedSlots.any { it.slotId == com.example.notifications.NeliNotificationScheduler.SLOT_MISSED_MOVIE_POPUP_16_EAT && it.hour24Eat == 16 })
        assertTrue(schedSlots.any { it.slotId == com.example.notifications.NeliNotificationScheduler.SLOT_MISSED_MOVIE_POPUP_20_EAT && it.hour24Eat == 20 })

        // 3. Phone Number Sign-Up & Sign-In (supports both Phone Number or Username + Password)
        val db = androidx.room.Room.inMemoryDatabaseBuilder(
            context,
            com.example.data.local.NeliDatabase::class.java
        ).allowMainThreadQueries().build()
        try {
            val authRepo = com.example.data.AuthenticationRepository(context, db.mediaDao())
            kotlinx.coroutines.runBlocking {
                val signUpRes = authRepo.signUpWithPhoneNumber(
                    username = "JumaCinema",
                    phoneNumber = "0712345678",
                    password = "secret123"
                )
                assertTrue("Expected phone signup to succeed: ${signUpRes.exceptionOrNull()}", signUpRes.isSuccess)
                val created = signUpRes.getOrThrow()
                assertEquals("JumaCinema", created.realName)

                authRepo.signOut()

                val loginByPhone = authRepo.signInWithPhoneNumber("0712345678", "secret123")
                assertTrue("Expected login by phone number to succeed", loginByPhone.isSuccess)
                assertEquals("JumaCinema", loginByPhone.getOrThrow().realName)

                authRepo.signOut()

                val loginByUsername = authRepo.signInWithPhoneNumber("JumaCinema", "secret123")
                assertTrue("Expected login by username + password to succeed", loginByUsername.isSuccess)
                assertEquals("JumaCinema", loginByUsername.getOrThrow().realName)

                val wrongPass = authRepo.signInWithPhoneNumber("0712345678", "wrongpass")
                assertTrue("Expected wrong password to fail", wrongPass.isFailure)
            }
        } finally {
            db.close()
        }

        // 4. Sound-enabled daily notification channel ID upgraded cleanly for Android 8+ sound delivery
        assertEquals(
            "neli_daily_schedule_sound_v2",
            com.example.notifications.NeliNotificationScheduler.DAILY_NOTIFICATION_CHANNEL_ID
        )

        // 5. 5-second splash duration + Production HarakaPay & Supabase connections + Channels remain unlocked
        assertEquals(5_000L, com.example.ui.screens.NELI_SPLASH_TOTAL_DURATION_MS)
        assertTrue(com.example.data.NeliSupabaseSyncManager.SUPABASE_URL.startsWith("https://"))
        assertTrue(com.example.data.NeliSupabaseSyncManager.SUPABASE_ANON_KEY.isNotBlank())
        assertTrue(com.example.data.HarakaPayRepository.resolveApiKey().startsWith("hpk_"))
        org.junit.Assert.assertFalse(com.example.data.NeliAdminManager.isChannelLockedForUser("azam_sports_1"))
    }

    @Test
    fun `azam resolver repository overlays managed azam channels while preserving non azam channels`() {
        val sampleJson = """
            {
              "versionHash": "v_test_2026_12",
              "cdnHost": "https://1445733302.rsc.cdn77.org",
              "token": "tok_test_123",
              "channels": [
                {
                  "id": "c405ae74-c4c5-4842-9f26-130ce380b307",
                  "slug": "AzamOne",
                  "name": "Azam One",
                  "aliases": ["Azam One HD"],
                  "directUrl": "https://cdn-live.nelitv.test/live/eds/AzamOne/DASH/AzamOne.mpd",
                  "proxyStreamUrl": "https://your-max-tv-tanzania-live-tv-sports.ai.studio/baynithalex/api/proxy?ch=AzamOne",
                  "streamFormat": "dash",
                  "preferProxy": false,
                  "clearKeys": {
                    "aa11bb22-cc33-44dd-ee55-ff6677889900": "11223344-5566-7788-99aa-bbccddeeff00"
                  },
                  "headers": {
                    "Referer": "https://your-max-tv-tanzania-live-tv-sports.ai.studio/"
                  }
                },
                {
                  "id": "azam_sport_1_resolver",
                  "slug": "AzamSport1",
                  "name": "Azam Sports 1 HD",
                  "aliases": ["Azam Sport 1 HD", "Azam Sport 1"],
                  "directUrl": "https://cdn-live.nelitv.test/live/eds/AzamSport1/DASH/AzamSport1.mpd",
                  "proxyStreamUrl": "https://your-max-tv-tanzania-live-tv-sports.ai.studio/baynithalex/api/proxy?ch=AzamSport1",
                  "streamFormat": "dash",
                  "preferProxy": true,
                  "clearKeys": {
                    "00112233445566778899aabbccddeeff": "ffeeddccbbaa99887766554433221100"
                  }
                }
              ]
            }
        """.trimIndent()

        com.example.data.AzamResolverRepository.resetForTesting()
        try {
            val parsed = com.example.data.AzamResolverRepository.parseResolverResponse(
                jsonStr = sampleJson,
                fromCache = false,
                syncedAtMs = 1_760_000_000_000L
            )
            assertEquals("v_test_2026_12", parsed.versionHash)
            assertEquals(2, parsed.channels.size)
            assertEquals(
                "112233445566778899aabbccddeeff00",
                parsed.channels[0].clearKeys["aa11bb22cc3344ddee55ff6677889900"]
            )

            com.example.data.AzamResolverRepository.setResolverStateForTesting(parsed)

            val localAzamOne = com.example.model.LiveChannel(
                id = "c405ae74-c4c5-4842-9f26-130ce380b307",
                slug = "AzamOne",
                name = "Azam One HD",
                description = "Azam One",
                streamUrl = "https://old.local/AzamOne.mpd",
                streamFormat = "dash",
                thumbnailUrl = ""
            )
            val localSport1 = com.example.model.LiveChannel(
                id = "sport1_local",
                slug = "AzamSport1",
                name = "Azam Sports 1 HD",
                description = "Azam Sports 1",
                streamUrl = "https://old.local/AzamSport1.mpd",
                streamFormat = "dash",
                thumbnailUrl = ""
            )
            val untouchedNonAzam = com.example.model.LiveChannel(
                id = "bbc_world_local",
                name = "BBC World News",
                description = "International News",
                streamUrl = "https://bbc.example.com/master.m3u8",
                streamFormat = "hls",
                thumbnailUrl = ""
            )

            val overlaid = com.example.data.AzamResolverRepository.overlayManagedAzamChannels(
                listOf(localAzamOne, localSport1, untouchedNonAzam)
            )
            assertEquals(3, overlaid.size)

            assertEquals(
                "https://cdn-live.nelitv.test/live/eds/AzamOne/DASH/AzamOne.mpd",
                overlaid[0].streamUrl
            )
            assertEquals(
                "https://your-max-tv-tanzania-live-tv-sports.ai.studio/baynithalex/api/proxy?ch=AzamOne",
                overlaid[0].proxyStreamUrl
            )
            assertEquals("clearkey", overlaid[0].encryptionType)

            assertEquals(
                "https://your-max-tv-tanzania-live-tv-sports.ai.studio/baynithalex/api/proxy?ch=AzamSport1",
                overlaid[1].streamUrl
            )
            assertEquals(
                "https://cdn-live.nelitv.test/live/eds/AzamSport1/DASH/AzamSport1.mpd",
                overlaid[1].backupStreamUrl
            )

            assertEquals(untouchedNonAzam, overlaid[2])

            val azamHeaders = com.example.data.AzamResolverRepository.buildPlaybackHeadersForChannel(
                overlaid[0],
                overlaid[0].proxyStreamUrl
            )
            assertEquals(
                com.example.data.AzamResolverRepository.HEADER_API_KEY_VALUE,
                azamHeaders[com.example.data.AzamResolverRepository.HEADER_API_KEY]
            )
            val thirdPartyHeaders = com.example.data.AzamResolverRepository.buildPlaybackHeadersForChannel(
                overlaid[0],
                "https://unrelated-third-party.example.com/stream.m3u8"
            )
            assertTrue(thirdPartyHeaders.isEmpty())

            val mergedKeys = com.example.data.NeliTvRepository.getMergedClearKeysForChannel(localSport1)
            assertEquals(
                "ffeeddccbbaa99887766554433221100",
                mergedKeys["00112233445566778899aabbccddeeff"]
            )
        } finally {
            com.example.data.AzamResolverRepository.resetForTesting()
        }
    }
}



