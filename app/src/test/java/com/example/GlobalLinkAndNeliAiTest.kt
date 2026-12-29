package com.example

import android.content.Context
import com.example.ai.NeliAiFeatureFlags
import com.example.ai.NeliAiGlobalLinkController
import com.example.globallink.CatalogService
import com.example.globallink.DeviceCommunicationService
import com.example.globallink.DeviceConnectionState
import com.example.globallink.FirebaseService
import com.example.globallink.GlobalLinkApiClient
import com.example.globallink.GlobalLinkEndpoints
import com.example.globallink.GlobalLinkRemoteCommand
import com.example.globallink.GlobalLinkResult
import com.example.globallink.MovieService
import com.example.globallink.NeliAiPersonalityMode
import com.example.globallink.NeliPlayAppActionHost
import com.example.globallink.PlaybackService
import com.example.globallink.ProviderRouteStatus
import com.example.globallink.SeriesService
import com.example.globallink.YouTubeService
import com.example.model.LiveChannel
import com.example.model.MediaContent
import com.example.player.LivePlayerController
import com.example.ui.components.BottomNavTab
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.net.InetSocketAddress
import java.util.concurrent.CopyOnWriteArrayList

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class GlobalLinkAndNeliAiTest {

    private lateinit var context: Context
    private lateinit var server: HttpServer
    private lateinit var baseUrl: String
    private val testToken = "glc_test_secret_token_987654321"

    private val capturedAuthHeaders = CopyOnWriteArrayList<String>()
    private val capturedRequests = CopyOnWriteArrayList<Pair<String, String>>()
    private val capturedBodies = CopyOnWriteArrayList<String>()

    @Volatile
    private var advertiseTmdbIntegration: Boolean = false

    @Volatile
    private var forceGlobalLinkError: Boolean = false

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        capturedAuthHeaders.clear()
        capturedRequests.clear()
        capturedBodies.clear()
        advertiseTmdbIntegration = false
        forceGlobalLinkError = false

        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        baseUrl = "http://127.0.0.1:${server.address.port}"

        server.createContext("/") { ex ->
            val method = ex.requestMethod
            val path = ex.requestURI.rawPath
            val auth = ex.requestHeaders.getFirst("Authorization").orEmpty()
            val bodyStr = ex.requestBody.bufferedReader(Charsets.UTF_8).readText()
            capturedRequests.add(method to path)
            if (auth.isNotBlank()) capturedAuthHeaders.add(auth)
            if (bodyStr.isNotBlank()) capturedBodies.add(bodyStr)

            fun respond(code: Int, json: String) {
                val bytes = json.toByteArray(Charsets.UTF_8)
                ex.responseHeaders.add("Content-Type", "application/json")
                ex.sendResponseHeaders(code, bytes.size.toLong())
                ex.responseBody.use { it.write(bytes) }
            }

            if (forceGlobalLinkError && path != GlobalLinkEndpoints.HEALTH) {
                respond(503, JSONObject().put("error", "GLOBAL LINK temporarily unavailable").toString())
                return@createContext
            }

            when {
                path == GlobalLinkEndpoints.HEALTH -> {
                    if (forceGlobalLinkError) {
                        respond(503, JSONObject().put("error", "Service unavailable").toString())
                    } else {
                        respond(
                            200,
                            JSONObject()
                                .put("ok", true)
                                .put("service", "global-link-ai-driver")
                                .put("api_version", "v1")
                                .put("protocol", "glp/1.0")
                                .put("connected_devices", 2)
                                .put("configured_ai_providers", JSONArray().put("gemini"))
                                .toString()
                        )
                    }
                }

                auth != "Bearer $testToken" -> {
                    respond(401, JSONObject().put("error", "Invalid bearer token").toString())
                }

                path == GlobalLinkEndpoints.AUTH_ME -> {
                    respond(
                        200,
                        JSONObject()
                            .put("app", JSONObject().put("id", "app_neliplay").put("name", "NeliPlay"))
                            .put("token", JSONObject().put("id", "tok_neli_01"))
                            .put("scopes", JSONArray().put("ai:command").put("devices:command"))
                            .toString()
                    )
                }

                path == GlobalLinkEndpoints.DISCOVERY -> {
                    val tools = JSONArray()
                    val integrations = JSONArray()
                    if (advertiseTmdbIntegration) {
                        integrations.put(
                            JSONObject()
                                .put("id", "tmdb")
                                .put("name", "TMDB")
                                .put("enabled", true)
                                .put("status", "connected")
                                .put("actions", JSONArray().put("search_movies").put("search_tv"))
                        )
                        tools.put(
                            JSONObject()
                                .put("name", "tmdb.search_movies")
                                .put("kind", "integration_action")
                                .put("integration_id", "tmdb")
                                .put("action_id", "search_movies")
                                .put("description", "Search TMDB movies via GLOBAL LINK")
                        )
                        tools.put(
                            JSONObject()
                                .put("name", "tmdb.search_tv")
                                .put("kind", "integration_action")
                                .put("integration_id", "tmdb")
                                .put("action_id", "search_tv")
                                .put("description", "Search TMDB series via GLOBAL LINK")
                        )
                    }
                    respond(
                        200,
                        JSONObject()
                            .put("protocol", "glp/1.0")
                            .put("integrations", integrations)
                            .put("tools", tools)
                            .toString()
                    )
                }

                path == GlobalLinkEndpoints.TOOLS_EXECUTE -> {
                    val req = JSONObject(bodyStr.ifBlank { "{}" })
                    val params = req.optJSONObject("params") ?: JSONObject()
                    val q = params.optString("query", "Inception")
                    respond(
                        200,
                        JSONObject()
                            .put("ok", true)
                            .put(
                                "results",
                                JSONArray().put(
                                    JSONObject()
                                        .put("id", 27205)
                                        .put("title", "$q (GLOBAL LINK)")
                                        .put("overview", "Served from GLOBAL LINK TMDB integration.")
                                        .put("release_date", "2010-07-16")
                                        .put("vote_average", 8.8)
                                )
                            )
                            .toString()
                    )
                }

                path == GlobalLinkEndpoints.AI_SETTINGS -> {
                    val req = JSONObject(bodyStr.ifBlank { "{}" })
                    respond(200, JSONObject().put("ok", true).put("settings", req).toString())
                }

                path == GlobalLinkEndpoints.AI_COMMAND -> {
                    val req = JSONObject(bodyStr.ifBlank { "{}" })
                    val convId = req.optString("conversation_id", "").ifBlank { "conv_shared_001" }
                    val text = req.optString("command", req.optString("text", ""))
                    respond(
                        200,
                        JSONObject()
                            .put("ok", true)
                            .put("conversation_id", convId)
                            .put("provider", "gemini")
                            .put("model", "gemini-2.5-flash")
                            .put("reply", "GLOBAL LINK response to: $text")
                            .toString()
                    )
                }

                path == GlobalLinkEndpoints.CONVERSATIONS && method == "GET" -> {
                    respond(
                        200,
                        JSONObject()
                            .put(
                                "conversations",
                                JSONArray().put(
                                    JSONObject()
                                        .put("id", "conv_shared_001")
                                        .put("title", "Shared Neli AI Memory")
                                )
                            )
                            .toString()
                    )
                }

                path.startsWith("${GlobalLinkEndpoints.CONVERSATIONS}/") && method == "GET" -> {
                    respond(
                        200,
                        JSONObject()
                            .put(
                                "messages",
                                JSONArray().put(
                                    JSONObject()
                                        .put("id", "msg_1")
                                        .put("role", "assistant")
                                        .put("content", "Welcome back! Shared memory synced.")
                                )
                            )
                            .toString()
                    )
                }

                path == GlobalLinkEndpoints.DEVICES_REGISTER -> {
                    val req = JSONObject(bodyStr.ifBlank { "{}" })
                    respond(
                        200,
                        JSONObject()
                            .put(
                                "device",
                                JSONObject()
                                    .put("id", "dev_tv_001")
                                    .put("name", req.optString("name", "NeliPlay TV"))
                                    .put("device_type", req.optString("device_type", "android_tv"))
                                    .put("paired", false)
                            )
                            .toString()
                    )
                }

                path == GlobalLinkEndpoints.DEVICES_PAIR_ISSUE -> {
                    respond(
                        200,
                        JSONObject()
                            .put("pairing_code", "482910")
                            .put("qr_payload", "globallink://pair?code=482910")
                            .put("expires_at", "2026-12-31T23:59:59Z")
                            .toString()
                    )
                }

                path == GlobalLinkEndpoints.DEVICES_PAIR_CONFIRM -> {
                    respond(
                        200,
                        JSONObject()
                            .put(
                                "device",
                                JSONObject()
                                    .put("id", "dev_tv_001")
                                    .put("name", "NeliPlay TV")
                                    .put("device_type", "android_tv")
                                    .put("paired", true)
                            )
                            .toString()
                    )
                }

                path.endsWith("/unpair") -> {
                    respond(200, JSONObject().put("unpaired", true).toString())
                }

                path.endsWith("/ack") -> {
                    respond(200, JSONObject().put("acknowledged", true).toString())
                }

                path.endsWith("/result") -> {
                    respond(200, JSONObject().put("recorded", true).toString())
                }

                else -> {
                    respond(404, JSONObject().put("error", "Not found: $path").toString())
                }
            }
        }
        server.start()
    }

    @After
    fun tearDown() {
        server.stop(0)
    }

    private fun createClient(token: String = testToken): GlobalLinkApiClient =
        GlobalLinkApiClient(
            baseUrlProvider = { baseUrl },
            tokenProvider = { token }
        )

    private fun sampleChannel(id: String = "ch_azam_1", name: String = "Azam Sports 1") = LiveChannel(
        id = id,
        name = name,
        description = "Live Sports",
        streamUrl = "https://stream.example.com/azam1.m3u8",
        streamFormat = "hls",
        thumbnailUrl = "",
        categories = listOf("Sports"),
        isLiveBroadcast = true
    )

    private fun sampleMovie(
        id: String = "mov_zanzibar",
        title: String = "Mission Zanzibar",
        streamUrl: String = "https://cdn.example.com/zanzibar.mp4"
    ) = MediaContent(
        id = id,
        title = title,
        type = "movie",
        posterUrl = "",
        backdropUrl = "",
        streamUrl = streamUrl,
        genre = "Action",
        duration = "1h 45m",
        rating = "8.4",
        synopsis = "Action thriller set in Zanzibar"
    )

    @Test
    fun `1_legacy_neli_ai_removed_and_feature_flag_activated`() {
        assertTrue("Rebuilt Neli AI should be active", NeliAiFeatureFlags.IS_AI_ENABLED)
        val removedClasses = listOf(
            "com.example.ai.NeliAiEngine",
            "com.example.ai.NeliAiMemoryStore",
            "com.example.ai.NeliSiriAssistantEngine",
            "com.example.ai.NeliAiSystemOverlayService",
            "com.example.ai.NeliAiAssistantSheet",
            "com.example.ai.NeliAiSetupScreen",
            "com.example.ai.NeliDeviceControlExecutor"
        )
        removedClasses.forEach { className ->
            val exists = runCatching { Class.forName(className) }.isSuccess
            assertFalse("Legacy AI class $className must be removed", exists)
        }
    }

    @Test
    fun `2_global_link_auth_bearer_header_secret_scrubbing_and_safe_websocket_url`() = runBlocking {
        val client = createClient()
        val health = client.getHealth()
        assertTrue(health is GlobalLinkResult.Success)
        assertEquals("global-link-ai-driver", (health as GlobalLinkResult.Success).data.service)

        val me = client.getAuthMe()
        assertTrue(me is GlobalLinkResult.Success)
        assertEquals("NeliPlay", (me as GlobalLinkResult.Success).data.appName)
        assertTrue(capturedAuthHeaders.contains("Bearer $testToken"))

        // Permanent client token must NEVER appear in WebSocket URL query string
        val wsUrl = client.buildWebSocketUrl("dev_tv_001")
        assertTrue(wsUrl.startsWith("ws://127.0.0.1:"))
        assertTrue(wsUrl.contains("device_id=dev_tv_001"))
        assertFalse("Token must never be in WS query string", wsUrl.contains(testToken))
        assertFalse("Token must never be in WS query string", wsUrl.contains("token="))

        // Secret scrubbing removes raw tokens and bearer headers
        val scrubbed = GlobalLinkApiClient.scrubSecrets(
            "Auth failed for Bearer $testToken using $testToken",
            testToken
        )
        assertFalse(scrubbed.contains(testToken))
        assertTrue(scrubbed.contains("[REDACTED]"))
    }

    @Test
    fun `3_neli_ai_personality_modes_shared_memory_and_honest_failure_without_legacy_fallback`() = runBlocking {
        // Seed obsolete legacy SharedPreferences and verify rebuilt controller purges it safely
        val legacyPrefs = context.getSharedPreferences("neli_ai_brain_memory_v1", Context.MODE_PRIVATE)
        legacyPrefs.edit().putString("old_key", "legacy_ai_data").commit()

        val client = createClient()
        val playback = PlaybackService(context, CatalogService(client))
        val controller = NeliAiGlobalLinkController(context, client, playback)

        assertTrue(
            "Obsolete legacy AI SharedPreferences should be cleared on startup",
            legacyPrefs.all.isEmpty()
        )

        controller.refreshConnectionAndConversations()
        assertTrue(controller.uiState.value.isGlobalLinkReachable)
        assertTrue(controller.uiState.value.isAuthenticated)
        assertEquals("conv_shared_001", controller.uiState.value.activeConversationId)
        assertEquals(1, controller.uiState.value.messages.size)

        // Verify all 3 personality modes route cleanly to GLOBAL LINK
        for (mode in listOf(
            NeliAiPersonalityMode.FRIENDLY,
            NeliAiPersonalityMode.BUSINESS_FOCUS,
            NeliAiPersonalityMode.STUDY_NOTEBOOK
        )) {
            controller.selectPersonalityMode(mode)
            var replyText = ""
            controller.sendMessage("Suggest something great") { replyText = it }
            assertTrue(
                "Expected reply tagged with ${mode.displayTitle} / ${mode.responseMode}, got $replyText",
                replyText.contains(mode.displayTitle) && replyText.contains("response_mode=${mode.responseMode}")
            )
        }

        // Verify honest error reporting when GLOBAL LINK is down (ZERO silent fallback to old AI)
        forceGlobalLinkError = true
        var failedReply = ""
        controller.sendMessage("Are you still online?") { failedReply = it }
        assertTrue("Must not invent fake reply when GLOBAL LINK fails", failedReply.isBlank())
        assertNotNull("Must surface real connectionError", controller.uiState.value.connectionError)
    }

    @Test
    fun `4_progressive_gateway_routes_through_global_link_when_available_and_preserves_existing_firebase_and_fallback`() = runBlocking {
        val client = createClient()
        val movieService = MovieService(client)
        val seriesService = SeriesService(client)
        val youtubeService = YouTubeService(client)

        // Existing Firebase responsibilities are explicitly preserved
        assertTrue(
            FirebaseService.SERVICE_OWNERSHIP_MAP.any {
                it.domain.contains("Authentication") && it.currentOwner.contains("Firebase") && it.migrationStatus == "RETAINED_UNCHANGED"
            }
        )
        assertTrue(
            FirebaseService.SERVICE_OWNERSHIP_MAP.any {
                it.domain.contains("Subscriptions") && it.migrationStatus == "RETAINED_UNCHANGED"
            }
        )
        assertEquals(ProviderRouteStatus.ORIGINAL_PROVIDER_FALLBACK, youtubeService.lastRouteStatus)

        // When GLOBAL LINK advertises an active TMDB integration action, MovieService uses GLOBAL LINK primary
        advertiseTmdbIntegration = true
        val glResult = movieService.searchMovies("Inception")
        assertEquals(ProviderRouteStatus.GLOBAL_LINK_PRIMARY, movieService.lastRouteStatus)
        assertTrue(glResult.discoveryItems.any { it.title.contains("Inception (GLOBAL LINK)") })

        // SeriesService also resolves via GLOBAL LINK when active
        val glSeries = seriesService.searchSeries("Dark")
        assertEquals(ProviderRouteStatus.GLOBAL_LINK_PRIMARY, seriesService.lastRouteStatus)
        assertTrue(glSeries.discoveryItems.isNotEmpty())
    }

    @Test
    fun `5_real_playback_service_and_android_tv_remote_command_pipeline_with_pairing_and_revocation`() = runBlocking {
        val client = createClient()
        val catalogService = CatalogService(client)
        val playbackService = PlaybackService(context, catalogService)

        var lastPlayedChannel: LiveChannel? = null
        var lastNavTab: BottomNavTab? = null
        var lastOpenedDetailsId: String? = null
        var playerClosed = false
        val channels = listOf(sampleChannel("ch_azam_1", "Azam Sports 1"), sampleChannel("ch_tbc", "TBC 1"))
        val movies = listOf(sampleMovie("mov_zanzibar", "Mission Zanzibar"))

        playbackService.actionHost = object : NeliPlayAppActionHost {
            override fun getActivePlayerController(): LivePlayerController? = null
            override fun getActiveChannel(): LiveChannel? = lastPlayedChannel
            override fun getLiveChannels(): List<LiveChannel> = channels
            override fun getMediaCatalog(): List<MediaContent> = movies
            override fun playChannel(channel: LiveChannel) {
                lastPlayedChannel = channel
            }
            override fun openMediaDetails(mediaId: String) {
                lastOpenedDetailsId = mediaId
            }
            override fun playMedia(media: MediaContent, episodeIndex: Int?): Boolean {
                lastPlayedChannel = media.toPlayableChannel()
                return true
            }
            override fun closePlayer() {
                playerClosed = true
                lastPlayedChannel = null
            }
            override fun navigateToTab(tab: BottomNavTab) {
                lastNavTab = tab
            }
        }

        // Real execution: open Live TV, switch channel, honest error for missing channel & no active player
        val openLive = playbackService.executeAuthorizedCommand("open_live_tv")
        assertTrue(openLive.ok)
        assertEquals(BottomNavTab.LIVE_TV, lastNavTab)

        val switchRes = playbackService.executeAuthorizedCommand("change_channel", JSONObject().put("channel", "Azam Sports 1"))
        assertTrue(switchRes.ok)
        assertEquals("Azam Sports 1", lastPlayedChannel?.name)

        val missingCh = playbackService.executeAuthorizedCommand("change_channel", JSONObject().put("channel", "NonExistentChannelXYZ"))
        assertFalse("Must never fake success for missing channel", missingCh.ok)

        val pauseNoPlayer = playbackService.executeAuthorizedCommand("pause")
        assertFalse("Must never fake pause success without active ExoPlayer", pauseNoPlayer.ok)

        val stopRes = playbackService.executeAuthorizedCommand("stop")
        assertTrue(stopRes.ok)
        assertTrue(playerClosed)

        // Android TV DeviceCommunicationService: register -> QR issue -> confirm -> execute remote command -> revoke
        context.getSharedPreferences("neli_global_link_device_v1", Context.MODE_PRIVATE).edit().clear().commit()
        val tvService = DeviceCommunicationService(
            context = context,
            apiClient = client,
            playbackService = playbackService,
            isAndroidTv = true
        )

        val reg = tvService.registerDevice("Living Room Android TV")
        assertTrue(reg is GlobalLinkResult.Success)
        assertEquals("dev_tv_001", tvService.state.value.deviceId)
        assertEquals("android_tv", tvService.state.value.deviceType)

        val qr = tvService.issueQrPairing()
        assertTrue(qr is GlobalLinkResult.Success)
        assertEquals("482910", (qr as GlobalLinkResult.Success).data.pairingCode)

        val confirm = tvService.confirmPairingCode("482910")
        assertTrue(confirm is GlobalLinkResult.Success)
        assertTrue(tvService.state.value.isPaired)

        // Receive real FRIDAY remote command on Android TV -> must ACK, execute on PlaybackService, and report RESULT
        val cmdResult = tvService.processIncomingCommand(
            GlobalLinkRemoteCommand(
                commandId = "cmd_friday_77",
                targetDeviceId = "dev_tv_001",
                command = "change_channel",
                params = JSONObject().put("channel", "Azam Sports 1"),
                status = "dispatched"
            )
        )
        assertTrue(cmdResult.ok)
        assertEquals("Azam Sports 1", lastPlayedChannel?.name)
        assertTrue(capturedRequests.any { it.second == "/api/v1/commands/cmd_friday_77/ack" })
        assertTrue(capturedRequests.any { it.second == "/api/v1/commands/cmd_friday_77/result" })

        // Reject command targeted to a different device ID
        val wrongTarget = tvService.processIncomingCommand(
            GlobalLinkRemoteCommand(
                commandId = "cmd_wrong_target",
                targetDeviceId = "dev_other_tv_999",
                command = "open_live_tv",
                params = JSONObject(),
                status = "dispatched"
            )
        )
        assertFalse(wrongTarget.ok)

        // Revoke / Unpair -> subsequent remote commands MUST be rejected
        val revokeRes = tvService.revokeAndUnpair()
        assertTrue(revokeRes is GlobalLinkResult.Success)
        assertEquals(DeviceConnectionState.REVOKED, tvService.state.value.connectionState)
        assertTrue(tvService.state.value.isRevoked)

        val rejectedAfterRevoke = tvService.processIncomingCommand(
            GlobalLinkRemoteCommand(
                commandId = "cmd_after_revoke",
                targetDeviceId = "dev_tv_001",
                command = "open_live_tv",
                params = JSONObject(),
                status = "dispatched"
            )
        )
        assertFalse("Revoked TV device must reject remote commands", rejectedAfterRevoke.ok)
        assertNull(lastOpenedDetailsId)
    }
}
