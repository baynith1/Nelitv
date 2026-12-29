package com.example

import com.example.data.NeliAppUpdateManager
import com.example.data.NeliFuzzySearchMatcher
import com.example.data.NeliLifecycleResumeGuard
import com.example.data.OfflineDownloadManager
import com.example.data.TmdbRepository
import com.example.model.ContentClassification
import com.example.model.MediaContent
import com.example.player.AdaptiveAbrPolicyController
import com.example.player.AdaptiveQualityTier
import com.example.player.BatteryPowerProfile
import com.example.player.NetworkQualityMode
import com.example.security.NeliMidnightSecurityManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File
import java.nio.charset.StandardCharsets

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class NeliPlayProductionOptimizationV2Test {

    @Before
    fun setUp() {
        NeliLifecycleResumeGuard.resetForTest()
    }

    // 1. Direct TMDB API Request Construction (v3 API Key & v4 Read Token via BuildConfig.TMDB_API_KEY)
    @Test
    fun tmdbDirectApi_supportsV3KeyV4BearerTokenQuoteStrippingAndRejectsPlaceholder() {
        assertEquals("", TmdbRepository.normalizeTmdbApiKey("YOUR_TMDB_API_KEY"))
        assertEquals("", TmdbRepository.normalizeTmdbApiKey("   "))
        assertEquals("abc123def456", TmdbRepository.normalizeTmdbApiKey(" \"abc123def456\" "))

        val v3Req = TmdbRepository.buildDirectTmdbRequest(
            pathAndQuery = "/search/multi?query=Inception%202010&page=1",
            rawApiKey = "sample_v3_key_12345"
        )
        assertNotNull("Expected valid direct TMDB v3 Request", v3Req)
        assertEquals(
            "https://api.themoviedb.org/3/search/multi?query=Inception%202010&page=1&api_key=sample_v3_key_12345",
            v3Req!!.url.toString()
        )

        val v4Token = "eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiJ0bWRiX3Rlc3RfdG9rZW4ifQ.signature_part_123456"
        val v4Req = TmdbRepository.buildDirectTmdbRequest(
            pathAndQuery = "search/multi?query=Batman&page=1",
            rawApiKey = v4Token
        )
        assertNotNull("Expected valid direct TMDB v4 Bearer Request", v4Req)
        assertEquals("https://api.themoviedb.org/3/search/multi?query=Batman&page=1", v4Req!!.url.toString())
        assertEquals("Bearer $v4Token", v4Req.header("Authorization"))
        assertFalse("v4 Bearer request should not append api_key query param", v4Req.url.toString().contains("api_key="))
    }

    // 2. Midnight Search Discovery & Access Control Gate
    @Test
    fun searchMatcher_indexesMidnightTitlesTagsGenresAndYears_andSecurityRemainsLocked() {
        val midnightMovie = MediaContent(
            id = "midnight_velvet_01",
            title = "Velvet Shadows",
            type = "movie",
            posterUrl = "https://cdn.example.com/velvet.jpg",
            backdropUrl = "https://cdn.example.com/velvet_bg.jpg",
            streamUrl = "https://cdn.example.com/velvet.m3u8",
            genre = "Romance",
            subGenres = listOf("Drama", "Late Night"),
            duration = "1h 48m",
            rating = "18+",
            synopsis = "A passionate midnight noir thriller set in Paris.",
            releaseYear = "2026",
            classification = ContentClassification.MIDNIGHT
        )

        val queries = listOf("velvet", "velvet shadows", "midnight", "18+", "mature", "2026", "romance")
        for (q in queries) {
            val pq = NeliFuzzySearchMatcher.prepareQuery(q)
            assertNotNull("PreparedQuery should not be null for '$q'", pq)
            val score = NeliFuzzySearchMatcher.scoreMediaPrepared(midnightMovie, pq!!)
            assertTrue("Expected positive match score for Midnight query '$q', got $score", score > 0)
        }

        // Verify Midnight Security Manager stays locked after lockMidnight()
        val appContext = RuntimeEnvironment.getApplication()
        NeliMidnightSecurityManager.lockMidnight(appContext)
        assertFalse(
            "Midnight vault must remain locked until explicitly unlocked",
            NeliMidnightSecurityManager.isMidnightUnlocked.value
        )
    }

    // 3. Offline Download Seeking & Media Integrity Verification
    @Test
    fun offlineIntegrity_acceptsSeekableMp4AndCompleteLocalHls_rejectsCorruptOrRemoteRefs() {
        val tempDir = File(RuntimeEnvironment.getApplication().cacheDir, "opt_v2_test_${System.nanoTime()}")
        tempDir.mkdirs()
        try {
            // Valid minimal MP4 with ftyp + moov + mdat boxes
            val validMp4 = File(tempDir, "valid.mp4")
            writeMinimalMp4(validMp4, includeMoov = true, truncateLastBox = false)
            assertTrue(
                "Complete MP4 with ftyp + moov must pass seekability verification",
                OfflineDownloadManager.verifyMp4SeekableStructure(validMp4)
            )

            // Corrupt MP4 missing moov atom (unseekable!)
            val moovlessMp4 = File(tempDir, "no_moov.mp4")
            writeMinimalMp4(moovlessMp4, includeMoov = false, truncateLastBox = false)
            assertFalse(
                "MP4 missing moov atom must be rejected",
                OfflineDownloadManager.verifyMp4SeekableStructure(moovlessMp4)
            )

            // Truncated MP4 whose box size exceeds EOF
            val truncatedMp4 = File(tempDir, "truncated.mp4")
            writeMinimalMp4(truncatedMp4, includeMoov = true, truncateLastBox = true)
            assertFalse(
                "Truncated MP4 must be rejected",
                OfflineDownloadManager.verifyMp4SeekableStructure(truncatedMp4)
            )

            // Complete local VOD HLS playlist (zero remote URLs, all local segments exist, #EXT-X-ENDLIST present)
            val hlsDir = File(tempDir, "hls_complete").apply { mkdirs() }
            File(hlsDir, "seg_00001.ts").writeBytes(ByteArray(256) { 0x47 })
            File(hlsDir, "seg_00002.ts").writeBytes(ByteArray(256) { 0x47 })
            val validPlaylist = File(hlsDir, "playlist.m3u8")
            validPlaylist.writeText(
                """
                #EXTM3U
                #EXT-X-VERSION:3
                #EXT-X-PLAYLIST-TYPE:VOD
                #EXT-X-TARGETDURATION:6
                #EXTINF:6.0,
                seg_00001.ts
                #EXTINF:6.0,
                seg_00002.ts
                #EXT-X-ENDLIST
                """.trimIndent()
            )
            assertTrue(
                "Complete local VOD HLS playlist with all segments present must verify",
                OfflineDownloadManager.verifyLocalHlsPlaylistComplete(validPlaylist)
            )

            // Broken HLS playlist referencing a remote HTTP URL (would buffer/fail offline!)
            val remoteRefPlaylist = File(hlsDir, "remote_ref.m3u8")
            remoteRefPlaylist.writeText(
                """
                #EXTM3U
                #EXT-X-TARGETDURATION:6
                #EXTINF:6.0,
                https://cdn.example.com/seg_00001.ts
                #EXT-X-ENDLIST
                """.trimIndent()
            )
            assertFalse(
                "HLS playlist containing any remote http/https URI must be rejected as incomplete offline package",
                OfflineDownloadManager.verifyLocalHlsPlaylistComplete(remoteRefPlaylist)
            )

            // Incomplete HLS playlist missing a segment file
            val missingSegPlaylist = File(hlsDir, "missing_seg.m3u8")
            missingSegPlaylist.writeText(
                """
                #EXTM3U
                #EXT-X-TARGETDURATION:6
                #EXTINF:6.0,
                seg_00001.ts
                #EXTINF:6.0,
                seg_99999.ts
                #EXT-X-ENDLIST
                """.trimIndent()
            )
            assertFalse(
                "HLS playlist referencing a missing local segment must be rejected",
                OfflineDownloadManager.verifyLocalHlsPlaylistComplete(missingSegPlaylist)
            )
        } finally {
            tempDir.deleteRecursively()
        }
    }

    // 4. Intelligent YouTube-Like Adaptive Bitrate (ABR) Policy Controller
    @Test
    fun abrController_fastDownscalesOnDrop_preventsOscillation_andRespectsManualAndSingleBitrate() {
        val abr = AdaptiveAbrPolicyController(initialTier = AdaptiveQualityTier.FULL_HD_1080P)
        abr.updateAvailableRenditions(4) // Multi-bitrate stream

        // A. Sudden bandwidth drop & thin buffer -> fast immediate downscale
        val dropDecision = abr.evaluate(
            estimatedBitrateBps = 500_000L,
            bufferedDurationMs = 1_400L,
            isBuffering = true,
            consecutiveRebufferCount = 1,
            isLive = false,
            networkMode = NetworkQualityMode.AUTO_ADAPTIVE,
            nowMs = 10_000L
        )
        assertTrue(
            "Expected immediate downscale below 1080p on bandwidth drop, got ${dropDecision.targetTier}",
            dropDecision.targetTier.ordinal > AdaptiveQualityTier.FULL_HD_1080P.ordinal
        )
        assertTrue("Multi-bitrate drop should apply track cap", dropDecision.shouldApplyTrackCap)
        val tierAfterDrop = dropDecision.targetTier

        // B. Momentary bandwidth spike during cooldown -> MUST NOT oscillate upward!
        val spikeDuringCooldown = abr.evaluate(
            estimatedBitrateBps = 8_000_000L,
            bufferedDurationMs = 18_000L,
            isBuffering = false,
            consecutiveRebufferCount = 0,
            isLive = false,
            networkMode = NetworkQualityMode.AUTO_ADAPTIVE,
            nowMs = 20_000L // only 10s elapsed (< 25s VOD cooldown)
        )
        assertEquals(
            "Must NOT upgrade during post-downscale cooldown",
            tierAfterDrop,
            spikeDuringCooldown.targetTier
        )

        // C. After cooldown + sustained high bandwidth for full stability window -> single-step upgrade ONLY
        var t = 40_000L
        var upgradedDecision = spikeDuringCooldown
        repeat(10) {
            upgradedDecision = abr.evaluate(
                estimatedBitrateBps = 9_000_000L,
                bufferedDurationMs = 20_000L,
                isBuffering = false,
                consecutiveRebufferCount = 0,
                isLive = false,
                networkMode = NetworkQualityMode.AUTO_ADAPTIVE,
                nowMs = t
            )
            t += 3_000L
        }
        assertEquals(
            "Should step UP by exactly 1 tier after cooldown + sustained stability",
            tierAfterDrop.ordinal - 1,
            upgradedDecision.targetTier.ordinal
        )

        // D. Manual override strictly respected
        val manualDecision = abr.evaluate(
            estimatedBitrateBps = 200_000L,
            bufferedDurationMs = 500L,
            isBuffering = true,
            consecutiveRebufferCount = 3,
            isLive = true,
            networkMode = NetworkQualityMode.STANDARD_480P,
            nowMs = t + 1_000L
        )
        assertTrue("Manual override flag must be active", manualDecision.manualOverrideActive)
        assertEquals(AdaptiveQualityTier.STANDARD_480P, manualDecision.targetTier)
        assertFalse("Manual mode must not emit adaptive cap overrides", manualDecision.shouldApplyTrackCap)

        // E. Single-bitrate stream honesty (never triggers fake ABR switches)
        val singleBitrateAbr = AdaptiveAbrPolicyController(initialTier = AdaptiveQualityTier.HD_720P)
        singleBitrateAbr.updateAvailableRenditions(1)
        val singleDecision = singleBitrateAbr.evaluate(
            estimatedBitrateBps = 300_000L,
            bufferedDurationMs = 1_000L,
            isBuffering = true,
            consecutiveRebufferCount = 1,
            isLive = false,
            networkMode = NetworkQualityMode.AUTO_ADAPTIVE,
            batteryPowerProfile = BatteryPowerProfile.OPTIMAL_POWER,
            nowMs = 5_000L
        )
        assertFalse("Single-bitrate stream must report isMultiBitrateStream=false", singleDecision.isMultiBitrateStream)
        // F. Default fast-start begins at lowest quality (240p) for instant Azam TV / Live TV / Movies open,
        //    then climbs smoothly upward once stable bandwidth & buffer are verified
        val fastStartAbr = AdaptiveAbrPolicyController()
        fastStartAbr.updateAvailableRenditions(4)
        assertEquals(
            "Default fast-start tier must begin at LOW_BANDO_240P for instant chap playback",
            AdaptiveQualityTier.LOW_BANDO_240P,
            fastStartAbr.currentTier
        )
        fastStartAbr.evaluate(
            estimatedBitrateBps = 2_500_000L,
            bufferedDurationMs = 8_000L,
            isBuffering = false,
            consecutiveRebufferCount = 0,
            isLive = true,
            networkMode = NetworkQualityMode.AUTO_ADAPTIVE,
            nowMs = 1_000L
        )
        val rampedDecision = fastStartAbr.evaluate(
            estimatedBitrateBps = 2_500_000L,
            bufferedDurationMs = 8_000L,
            isBuffering = false,
            consecutiveRebufferCount = 0,
            isLive = true,
            networkMode = NetworkQualityMode.AUTO_ADAPTIVE,
            nowMs = 6_000L
        )
        assertEquals(
            "After 4s+ stable startup playback, fast-start should step up smoothly to 360p",
            AdaptiveQualityTier.DATA_SAVER_360P,
            rampedDecision.targetTier
        )

        // G. Verify Android TV & Mobile native ExoPlayer ABR constants prevent 1-second rebuffer loops
        assertEquals(25_000, com.example.player.LivePlayerController.TV_ADAPTIVE_MAX_DURATION_FOR_QUALITY_DECREASE_MS)
        assertEquals(12_000, com.example.player.LivePlayerController.TV_ADAPTIVE_MIN_DURATION_FOR_QUALITY_INCREASE_MS)
        assertEquals(25_000, com.example.player.LivePlayerController.ADAPTIVE_MAX_DURATION_FOR_QUALITY_DECREASE_MS)
    }

    // 5. Lifecycle Resume & Background Persistence Guard
    @Test
    fun lifecycleResumeGuard_throttlesDuplicateForegroundSyncsAndRedundantDiskSnapshots() {
        assertTrue("First foreground sync should execute", NeliLifecycleResumeGuard.shouldRunForegroundSync(10_000L))
        assertFalse(
            "Immediate resume 5s later must skip duplicate sync",
            NeliLifecycleResumeGuard.shouldRunForegroundSync(15_000L)
        )
        assertTrue(
            "Resume after TTL (180s+) should allow fresh sync",
            NeliLifecycleResumeGuard.shouldRunForegroundSync(200_000L)
        )

        assertTrue(
            "First non-empty catalog snapshot onStop should persist",
            NeliLifecycleResumeGuard.shouldPersistCatalogSnapshotOnStop(10_000L, catalogItemCount = 240)
        )
        assertFalse(
            "Quick background switch with unchanged catalog size must skip redundant disk write",
            NeliLifecycleResumeGuard.shouldPersistCatalogSnapshotOnStop(20_000L, catalogItemCount = 240)
        )
        assertTrue(
            "Background switch after new items arrived should persist updated catalog",
            NeliLifecycleResumeGuard.shouldPersistCatalogSnapshotOnStop(25_000L, catalogItemCount = 255)
        )
    }

    // 6. Automatic App Update Manifest Evaluation & SHA-256 Integrity Verification
    @Test
    fun autoUpdate_syncsBuildConfigVersion_parsesManifest_enforcesMinVersion_andVerifiesSha256() {
        assertEquals(BuildConfig.VERSION_NAME, NeliAppUpdateManager.CURRENT_APP_VERSION_NAME)
        assertEquals(BuildConfig.VERSION_CODE.toLong(), NeliAppUpdateManager.CURRENT_APP_VERSION_CODE)

        val manifestJson = """
            {
              "versionCode": 600,
              "versionName": "6.0.0",
              "downloadUrl": "https://github.com/baynith1/Nelitv/releases/download/v6.0.0/Nelitv-release.apk",
              "apkSize": 64000000,
              "sha256": "abc123",
              "releaseNotes": "Performance V2",
              "mandatory": false,
              "minSupportedVersion": 595
            }
        """.trimIndent()

        val manifest = NeliAppUpdateManager.parseUpdateManifestJson(manifestJson)
        assertNotNull("Manifest JSON should parse cleanly", manifest)
        assertEquals(600L, manifest!!.versionCode)
        assertEquals("6.0.0", manifest.versionName)
        assertEquals(595L, manifest.minSupportedVersion)

        // Installed 593 < minSupportedVersion 595 => MUST be flagged mandatory!
        val evalBelowMin = NeliAppUpdateManager.evaluateManifestUpdate(
            manifest = manifest,
            installedVersionCode = 593L,
            installedVersionName = "5.9.3"
        )
        assertTrue("Should detect newer versionCode", evalBelowMin.isUpdateAvailable)
        assertTrue("Should enforce mandatory update when below minSupportedVersion", evalBelowMin.isMandatory)

        // Installed 598 >= minSupportedVersion 595 => Optional update
        val evalOptional = NeliAppUpdateManager.evaluateManifestUpdate(
            manifest = manifest,
            installedVersionCode = 598L,
            installedVersionName = "5.9.8"
        )
        assertTrue("Should detect newer versionCode", evalOptional.isUpdateAvailable)
        assertFalse("Should remain optional when >= minSupportedVersion and mandatory=false", evalOptional.isMandatory)

        // Installed 600 => Already up to date
        val evalCurrent = NeliAppUpdateManager.evaluateManifestUpdate(
            manifest = manifest,
            installedVersionCode = 600L,
            installedVersionName = "6.0.0"
        )
        assertFalse("Already-installed versionCode must NOT trigger update", evalCurrent.isUpdateAvailable)

        // SHA-256 + ZIP magic integrity verification
        val fakeApk = File(RuntimeEnvironment.getApplication().cacheDir, "verify_apk_${System.nanoTime()}.apk")
        try {
            val payload = byteArrayOf(0x50, 0x4B, 0x03, 0x04, 0x14, 0x00, 0x08, 0x00, 0x01, 0x02, 0x03, 0x04)
            fakeApk.writeBytes(payload)
            val realSha = NeliAppUpdateManager.computeFileSha256Hex(fakeApk)
            assertTrue(
                "Valid ZIP/APK matching exact SHA-256 and size must pass integrity check",
                NeliAppUpdateManager.verifyApkFileIntegrity(
                    file = fakeApk,
                    expectedSha256 = "sha256:$realSha",
                    expectedSizeBytes = payload.size.toLong(),
                    minBytes = 4L
                )
            )
            assertFalse(
                "Tampered/mismatched SHA-256 must fail integrity check",
                NeliAppUpdateManager.verifyApkFileIntegrity(
                    file = fakeApk,
                    expectedSha256 = "0000000000000000000000000000000000000000000000000000000000000000",
                    expectedSizeBytes = payload.size.toLong(),
                    minBytes = 4L
                )
            )
        } finally {
            fakeApk.delete()
        }
    }

    private fun writeMinimalMp4(file: File, includeMoov: Boolean, truncateLastBox: Boolean) {
        val baos = ByteArrayOutputStream()
        val dos = DataOutputStream(baos)

        // ftyp box (16 bytes)
        dos.writeInt(16)
        dos.write("ftyp".toByteArray(StandardCharsets.US_ASCII))
        dos.write("isom".toByteArray(StandardCharsets.US_ASCII))
        dos.writeInt(0)

        if (includeMoov) {
            // moov box (16 bytes)
            dos.writeInt(16)
            dos.write("moov".toByteArray(StandardCharsets.US_ASCII))
            dos.write(ByteArray(8))
        }

        // mdat box
        if (truncateLastBox) {
            dos.writeInt(500) // declares 500 bytes, only writes 16
            dos.write("mdat".toByteArray(StandardCharsets.US_ASCII))
            dos.write(ByteArray(8))
        } else {
            dos.writeInt(16)
            dos.write("mdat".toByteArray(StandardCharsets.US_ASCII))
            dos.write(ByteArray(8))
        }
        dos.flush()
        file.writeBytes(baos.toByteArray())
    }
}
