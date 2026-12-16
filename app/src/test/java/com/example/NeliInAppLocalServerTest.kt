package com.example

import com.example.ai.NeliAiFeatureFlags
import com.example.data.ChannelHealthGuardian
import com.example.data.ChannelRepository
import com.example.data.NeliInAppLocalServer
import com.example.data.NeliTvRepository
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.net.HttpURLConnection
import java.net.URL

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class NeliInAppLocalServerTest {

    @After
    fun tearDown() {
        NeliInAppLocalServer.stop()
    }

    @Test
    fun aiFeaturesAreHiddenByMasterFlag() {
        assertFalse("All Neli AI features must be hidden when IS_AI_ENABLED is false", NeliAiFeatureFlags.IS_AI_ENABLED)
    }

    @Test
    fun embeddedInAppServerStartsAndServesHealthAppAndTokenEndpoints() {
        val port = NeliInAppLocalServer.ensureStarted()
        assertTrue("Expected bound loopback port > 0, got $port", port > 0)
        assertTrue(NeliInAppLocalServer.isRunning())

        // 1. /health
        val healthJson = JSONObject(httpGet("http://127.0.0.1:$port/health"))
        assertEquals("ok", healthJson.getString("status"))
        assertEquals("neli-inapp-server", healthJson.getString("engine"))
        assertTrue(healthJson.getInt("channels") >= 70)

        // 2. /api/app
        val appJson = JSONObject(httpGet("http://127.0.0.1:$port/api/app"))
        assertEquals("ok", appJson.getString("status"))
        assertTrue(appJson.getJSONArray("channels").length() >= 70)

        // 3. /api/cdn-token
        val tokJson = JSONObject(httpGet("http://127.0.0.1:$port/api/cdn-token"))
        assertEquals("neli-inapp-server", tokJson.getString("source"))
        assertTrue(tokJson.getBoolean("neverExpires"))
    }

    @Test
    fun proxyFailoverUsesLocalInAppServerInsteadOfDeadExternalHost() {
        val port = NeliInAppLocalServer.ensureStarted()
        assertTrue(port > 0)
        val proxyUrl = NeliTvRepository.buildProxyStreamUrl("https://example.com/live/stream.m3u8")
        assertTrue("Proxy URL must target 127.0.0.1 local server, got: $proxyUrl", proxyUrl.startsWith("http://127.0.0.1:$port/api/proxy-stream?url="))
        assertFalse("Proxy URL must never depend on dead nelitv.online", proxyUrl.contains("nelitv.online"))

        val tbc1 = ChannelRepository.channels.first { it.id == "tbc_1_live" }
        assertTrue("TBC 1 must have a non-empty verified streamUrl", tbc1.streamUrl.startsWith("http"))
        val chain = ChannelHealthGuardian.buildFailoverChain(tbc1)
        assertTrue(chain.isNotEmpty())
        assertTrue(chain.none { it.contains("nelitv.online", ignoreCase = true) })
    }

    @Test
    fun hlsManifestRelativeUrlsAreResolvedToAbsoluteUrls() {
        val raw = """
            #EXTM3U
            #EXT-X-VERSION:3
            #EXT-X-KEY:METHOD=AES-128,URI="keys/enc.key"
            #EXTINF:6.0,
            seg_001.ts
            #EXTINF:6.0,
            /alt/seg_002.ts
        """.trimIndent()
        val rewritten = NeliInAppLocalServer.rewriteHlsManifestRelativeUrls(
            manifest = raw,
            baseManifestUrl = "https://cdn.example.com/live/ch1/index.m3u8"
        )
        assertTrue(rewritten.contains("""URI="https://cdn.example.com/live/ch1/keys/enc.key""""))
        assertTrue(rewritten.contains("https://cdn.example.com/live/ch1/seg_001.ts"))
        assertTrue(rewritten.contains("https://cdn.example.com/alt/seg_002.ts"))
    }

    @Test
    fun streamZoneBackendEndpointsAndAzamChannelMappingWork() {
        assertEquals("https://streamzone.fun", NeliTvRepository.BASE_URL)
        assertEquals("https://streamzone.fun/api/cdn-token", ChannelRepository.DEFAULT_TOKEN_ENDPOINT_URL)
        assertEquals("https://streamzone.fun/api/channels", ChannelRepository.DEFAULT_CHANNELS_BACKUP_API_URL)

        val azam1 = ChannelRepository.channels.first { it.name.equals("Azam One", ignoreCase = true) }
        val azamSport1 = ChannelRepository.channels.first { it.name.contains("Azam Sports 1", ignoreCase = true) || it.name.contains("Azam Sport 1", ignoreCase = true) }
        assertEquals("AzamOne", com.example.data.StreamZoneBackendClient.resolveProviderChannelId(azam1))
        assertEquals("AzamSports1HD", com.example.data.StreamZoneBackendClient.resolveProviderChannelId(azamSport1))

        val parsedToken = com.example.data.StreamZoneBackendClient.parseTokenInfo(
            """{"token":"eyJtest.payload.sig","exp":0,"cdnHost":"https://cdnedgch2.azamtvltd.co.tz","source":"db-fallback","provider":"aztv"}"""
        )
        assertEquals("https://cdnedgch2.azamtvltd.co.tz", parsedToken?.cdnHost)
        assertEquals("eyJtest.payload.sig", parsedToken?.token)

        val rewritten = ChannelRepository.normalizeDashStreamUrl(
            "https://1445733302.rsc.cdn77.org/live/eds/AzamOne/DASH/AzamOne.mpd"
        )
        assertTrue(
            "Expected Azam URL to rewrite from dead cdn77 host to active cdnedgch2 host, got: $rewritten",
            rewritten.startsWith("https://cdnedgch2.azamtvltd.co.tz/tok_") && rewritten.endsWith("/live/eds/AzamOne/DASH/AzamOne.mpd")
        )

        val widevineChannel = azam1.copy(
            encryptionType = "widevine",
            widevineLicenseUrl = "https://license.example.com/wv",
            widevineAuthToken = "auth_xml_tok"
        )
        assertTrue(widevineChannel.isWidevine)
        assertFalse(widevineChannel.isClearKey)
        assertTrue(widevineChannel.isDash)
    }

    @Test
    fun embeddedChannelsJsonAndCdnTokenWorkWithoutFirebaseStorage() {
        // 1. Embedded cdn-token.json token & host are wired in code (no Firebase storage)
        assertEquals(
            com.example.data.StreamZoneEmbeddedCatalog.EMBEDDED_CDN_TOKEN,
            ChannelRepository.DEFAULT_AZAM_CDN_TOKEN
        )
        assertEquals(
            "https://cdnedgch2.azamtvltd.co.tz",
            ChannelRepository.DEFAULT_AZAM_CDN_HOST
        )

        // 2. All embedded playable channels from channels.json are included in ChannelRepository.channels
        assertTrue(
            "Expected >= 18 embedded channels, got ${com.example.data.StreamZoneEmbeddedCatalog.newPlayableChannels.size}",
            com.example.data.StreamZoneEmbeddedCatalog.newPlayableChannels.size >= 18
        )
        assertTrue(
            "Expected >= 90 total embedded channels, got ${ChannelRepository.channels.size}",
            ChannelRepository.channels.size >= 90
        )
        val channelIds = ChannelRepository.channels.map { it.id }.toSet()
        com.example.data.StreamZoneEmbeddedCatalog.newPlayableChannels.forEach { embedded ->
            assertTrue("Missing embedded channel ${embedded.name}", embedded.id in channelIds)
            assertTrue("Channel ${embedded.name} must have http streamUrl", embedded.streamUrl.startsWith("http"))
            assertFalse("Channel ${embedded.name} must not be excluded", ChannelRepository.isExcludedChannel(embedded.name, embedded.id))
            assertTrue("Channel ${embedded.name} priorityTier must be >= 0", embedded.priorityTier >= 0)
        }

        // 3. Azam Sport 5 is active and ordered directly after Azam Sport 4
        val azamSport5 = ChannelRepository.channels.first { it.id == "afrozstream:AzamSport5" }
        assertFalse(ChannelRepository.isExcludedChannel(azamSport5.name, azamSport5.id))
        assertEquals(2598, azamSport5.priorityTier)

        // 4. KIX Movies upgraded to instant-playing HLS
        val kix = ChannelRepository.channels.first { it.id == "4f36f2d1-ff7f-467b-b4f2-6f303263f28b" }
        assertEquals("hls", kix.streamFormat)
        assertFalse(kix.isDash)
        assertTrue(kix.streamUrl.startsWith("https://"))

        // 5. All non-Azam embedded channels from channels.json use instant HLS streams
        val nonAzamEmbedded = com.example.data.StreamZoneEmbeddedCatalog.newPlayableChannels.filter { !it.isAzam }
        assertTrue(nonAzamEmbedded.size >= 17)
        nonAzamEmbedded.forEach { ch ->
            assertEquals("Channel ${ch.name} should use HLS", "hls", ch.streamFormat)
            assertTrue("Channel ${ch.name} backupStreamUrl should be http(s)", ch.backupStreamUrl.startsWith("http"))
        }

        // 6. All 13 Azam/Tanzania direct Cloudflare relay URLs are preserved intact + 50-year expiry active
        val relayIds = listOf(
            "c405ae74-c4c5-4842-9f26-130ce380b307", // Azam One
            "008ffe6e-a30f-4ed1-9ddb-4033dde18576", // Azam Two
            "f56ca8c1-3d3f-4dd2-8d9d-b0b54b559f6e", // Sinema Zetu
            "R17JUvbCEzu2eTbjnE74",                 // Azam Sports 1 HD
            "f74ba826-f031-4e64-9ec1-f7ffa4e6ec0f", // Azam Sports 2 HD
            "1c976127-e8a4-4bd6-8e73-5da0edce369b", // Azam Sports 3 HD
            "244bcd50-b3bf-4d5e-8419-08cc7bad1a7c", // Azam Sports 4 HD
            "afrozstream:AzamSport5",               // Azam Sport 5
            "d7b415f7-d024-4c7f-a570-653367e8dc5c", // UTV
            "101e9c3f-de90-47fb-a69c-342be8a0bb80", // ZBC
            "b502217f-a9d0-4aef-99e6-8a784adedc65", // ZBC2
            "bba104f4-f5ac-41c9-aa36-7af71aaa1993", // Crown Tv
            "80e54146-1d9b-4c91-8f71-de0ea4866833"  // Wasafi
        )
        relayIds.forEach { rid ->
            val ch = ChannelRepository.channels.first { it.id == rid }
            assertTrue("Expected direct relay URL for ${ch.name}", ChannelRepository.isDirectSignedRelayUrl(ch.streamUrl))
            assertEquals(ch.streamUrl, ChannelRepository.normalizeDashStreamUrl(ch.streamUrl))
            assertEquals(ch.streamUrl, ChannelRepository.resolvePlayableAzamManifestUrl(ch.streamUrl))
        }
        assertTrue(ChannelRepository.EXTENDED_TOKEN_EXPIRY_EPOCH_SEC >= 3_300_000_000L)
        assertFalse(ChannelRepository.isActiveTokenExpired())
    }

    @Test
    fun gitHubRawChannelsJsonOverridesAndAppendsNewChannels() {
        assertEquals(
            "https://raw.githubusercontent.com/baynith1/Nelitv/refs/heads/main/channels.json",
            com.example.data.GitHubChannelsSyncClient.GITHUB_CHANNELS_RAW_URL
        )

        val sampleJson = """
            {
              "channels": [
                {
                  "id": "afrozstream:AzamSport5",
                  "name": "Azam Sport 5",
                  "streamFormat": "dash",
                  "streamUrl": "https://example.workers.dev/cdn-proxy/new5/AzamSports5.mpd?cdntoken=abc",
                  "clearKeys": {
                    "74d9bab77dd936fd9d0dba11736729ce": "0123456789abcdef0123456789abcdef"
                  }
                },
                {
                  "name": "Neli Bonus Sports HD",
                  "streamFormat": "hls",
                  "streamUrl": "https://cdn.example.com/bonus/index.m3u8",
                  "categories": ["sports"]
                }
              ]
            }
        """.trimIndent()

        val parsed = com.example.data.GitHubChannelsSyncClient.parseGitHubChannelsPayload(sampleJson)
        assertEquals(2, parsed.size)

        val merged = com.example.data.GitHubChannelsSyncClient.applyGitHubOverrides(
            baseChannels = ChannelRepository.channels,
            overrides = parsed
        )
        val updatedAzam5 = merged.first { it.id == "afrozstream:AzamSport5" }
        assertEquals("https://example.workers.dev/cdn-proxy/new5/AzamSports5.mpd?cdntoken=abc", updatedAzam5.streamUrl)
        assertEquals("0123456789abcdef0123456789abcdef", updatedAzam5.clearKeys["74d9bab77dd936fd9d0dba11736729ce"])

        val added = merged.first { it.name == "Neli Bonus Sports HD" }
        assertEquals("https://cdn.example.com/bonus/index.m3u8", added.streamUrl)
        assertEquals("hls", added.streamFormat)
    }

    private fun httpGet(url: String): String {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 5000
            readTimeout = 5000
        }
        assertEquals(200, conn.responseCode)
        return conn.inputStream.bufferedReader().use { it.readText() }
    }
}
