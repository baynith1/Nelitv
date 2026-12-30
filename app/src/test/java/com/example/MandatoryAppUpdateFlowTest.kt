package com.example

import android.content.Context
import android.content.Intent
import com.example.data.NeliAppUpdateDownloadService
import com.example.data.NeliAppUpdateManager
import com.example.data.NeliPackageReplacedReceiver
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
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MandatoryAppUpdateFlowTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        context.getSharedPreferences("neli_app_update_prefs", Context.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()
        NeliAppUpdateManager.resetSessionPopupStateForTest()
        NeliAppUpdateManager.cleanupAllDownloadedUpdateApks(context)
        NeliAppUpdateManager.initialize(context)
    }

    @Test
    fun newerSemanticVersionDetectedEvenWithFutureBuildTimestampAndNeverLoopsOnSameVersion() {
        val newerReleaseJson = """
            {
              "tag_name": "v9.9.9",
              "name": "NeliPlay v9.9.9 Official Release",
              "published_at": "2026-04-01T10:00:00Z",
              "body": "Mandatory security & speed update",
              "assets": [
                {
                  "name": "Nelitv-release.apk",
                  "browser_download_url": "https://github.com/baynith1/Nelitv/releases/download/v9.9.9/Nelitv-release.apk",
                  "updated_at": "2026-04-01T10:05:00Z"
                }
              ]
            }
        """.trimIndent()

        // Even if APP_BUILD_TIMESTAMP_MS is later than published_at, strictly newer semantic version MUST trigger update
        val parsedNewer = NeliAppUpdateManager.parseGitHubReleaseJson(
            rawJson = newerReleaseJson,
            currentVersionTag = "v5.9.3",
            installedPackageUpdateTimeMs = 1_700_000_000_000L,
            alreadyInstalledFingerprint = "",
            appBuildTimestampMs = 1_798_479_000_000L
        )
        assertNotNull(parsedNewer)
        assertTrue("Strictly newer semantic version v9.9.9 must be flagged as update", parsedNewer!!.isNewUpdateAvailable)
        assertEquals("v9.9.9", parsedNewer.versionTag)

        // Same version with or without leading "v" NEVER loops
        val sameReleaseNoV = """
            {
              "tag_name": "5.9.3",
              "name": "NeliPlay 5.9.3",
              "published_at": "2026-12-30T10:00:00Z",
              "assets": [
                {
                  "name": "Nelitv-release.apk",
                  "browser_download_url": "https://github.com/baynith1/Nelitv/releases/download/5.9.3/Nelitv-release.apk",
                  "updated_at": "2026-12-30T10:05:00Z"
                }
              ]
            }
        """.trimIndent()
        val parsedSame = NeliAppUpdateManager.parseGitHubReleaseJson(
            rawJson = sameReleaseNoV,
            currentVersionTag = "v5.9.3",
            installedPackageUpdateTimeMs = 1_700_000_000_000L,
            alreadyInstalledFingerprint = ""
        )
        assertNotNull(parsedSame)
        assertFalse("Same semantic version (5.9.3 vs v5.9.3) must NEVER trigger an update loop", parsedSame!!.isNewUpdateAvailable)
        assertFalse(NeliAppUpdateManager.showHomepageUpdatePopup.value)
    }

    @Test
    fun packageReplacedReceiverClearsUpdateLoopAndAutoDeletesAllDownloadedApks() {
        // 1. Seed a pending downloaded update APK + partial file + nested update APK to simulate real post-download state
        val mainApk = File(context.cacheDir, "Nelitv-update.apk").apply {
            writeBytes(byteArrayOf(0x50, 0x4B, 0x03, 0x04) + ByteArray(200 * 1024))
        }
        val partApk = File(context.cacheDir, "Nelitv-update.apk.part").apply {
            writeBytes(ByteArray(32 * 1024))
        }
        val subDir = File(context.cacheDir, "neli_updates").apply { mkdirs() }
        val nestedApk = File(subDir, "Nelitv-v9.9.9.apk").apply {
            writeBytes(ByteArray(64 * 1024))
        }
        assertTrue(mainApk.exists())
        assertTrue(partApk.exists())
        assertTrue(nestedApk.exists())

        val prefs = context.getSharedPreferences("neli_app_update_prefs", Context.MODE_PRIVATE)
        prefs.edit()
            .putString("pending_update_tag", "v9.9.9")
            .putString("pending_update_fingerprint", "v9.9.9|2026-04-01t10:05:00z|https://example.com/nelitv.apk")
            .putString("pending_update_asset_sha256", "abc123def456")
            .putBoolean("pending_auto_install_on_return", true)
            .commit()

        NeliAppUpdateManager.applyCloudUpdateInfo(
            latestVersion = "v9.9.9",
            apkUrl = "https://github.com/baynith1/Nelitv/releases/download/v9.9.9/Nelitv-release.apk",
            whatsNewNotes = "Mandatory update",
            isMandatory = true
        )
        assertTrue(NeliAppUpdateManager.releaseInfo.value.isNewUpdateAvailable)

        // 2. Android broadcasts MY_PACKAGE_REPLACED as soon as the user completes "Sanikisha / Install"
        val receiver = NeliPackageReplacedReceiver()
        receiver.onReceive(context, Intent(Intent.ACTION_MY_PACKAGE_REPLACED))

        // 3. All downloaded update APKs MUST be automatically deleted to free device storage
        assertFalse("Main update APK must be auto-deleted after install", mainApk.exists())
        assertFalse("Partial update APK must be auto-deleted after install", partApk.exists())
        assertFalse("Nested update APK must be auto-deleted after install", nestedApk.exists())

        // 4. Update flags & pending prefs MUST be cleared AND same release must NEVER re-prompt (zero update loop!)
        assertFalse(NeliAppUpdateManager.releaseInfo.value.isNewUpdateAvailable)
        assertFalse(NeliAppUpdateManager.showHomepageUpdatePopup.value)
        assertFalse(NeliAppUpdateManager.isMandatoryUpdateRequired.value)
        assertFalse(NeliAppUpdateManager.isInAppDownloadComplete.value)
        assertEquals("", prefs.getString("pending_update_tag", ""))
        assertFalse(prefs.getBoolean("pending_auto_install_on_return", false))

        // 5. Re-checking the same v9.9.9 release after install MUST NOT loop!
        NeliAppUpdateManager.applyCloudUpdateInfo(
            latestVersion = "v9.9.9",
            apkUrl = "https://github.com/baynith1/Nelitv/releases/download/v9.9.9/Nelitv-release.apk",
            whatsNewNotes = "Mandatory update",
            isMandatory = true
        )
        assertFalse(
            "Installed v9.9.9 must never re-prompt in an update loop",
            NeliAppUpdateManager.releaseInfo.value.isNewUpdateAvailable
        )
    }

    @Test
    fun cancelledInstallRetainsDownloadedApkAndPromptsImmediatelyOnReEntry() {
        val validHeaderApk = File(context.cacheDir, "Nelitv-update.apk").apply {
            writeBytes(byteArrayOf(0x50, 0x4B, 0x03, 0x04) + ByteArray(150 * 1024))
        }
        val prefs = context.getSharedPreferences("neli_app_update_prefs", Context.MODE_PRIVATE)
        prefs.edit()
            .putString("pending_update_tag", "v9.9.8")
            .putString("pending_update_apk_url", "https://github.com/baynith1/Nelitv/releases/download/v9.9.8/Nelitv-release.apk")
            .putBoolean("pending_auto_install_on_return", true)
            .commit()

        NeliAppUpdateManager.reconcileInstalledPackageState(context)

        assertTrue("Pending downloaded APK must be preserved if user cancelled install", validHeaderApk.exists())
        assertTrue("App must still know mandatory update v9.9.8 is required", NeliAppUpdateManager.releaseInfo.value.isNewUpdateAvailable)
        assertTrue("Downloaded APK must be flagged ready for 1-tap Sanikisha install", NeliAppUpdateManager.isInAppDownloadComplete.value)
        assertEquals("v9.9.8", NeliAppUpdateManager.releaseInfo.value.versionTag)

        // Clean up after test
        NeliAppUpdateManager.cleanupAllDownloadedUpdateApks(context)
    }

    @Test
    fun githubTagOnlyUpdatesWorkWithoutChangingVersionNameOrVersionCode() {
        // 1. User is on APK versionName=5.9.3 / versionCode=593. Developer publishes GitHub tag v5.9.4 (without changing build.gradle!)
        val releaseV594 = """
            {
              "tag_name": "v5.9.4",
              "name": "NeliPlay v5.9.4",
              "published_at": "2026-05-01T10:00:00Z",
              "assets": [
                {
                  "name": "Nelitv-release.apk",
                  "browser_download_url": "https://github.com/baynith1/Nelitv/releases/download/v5.9.4/Nelitv-release.apk",
                  "digest": "sha256:1111aaaa",
                  "updated_at": "2026-05-01T10:05:00Z"
                }
              ]
            }
        """.trimIndent()

        val parsed594 = NeliAppUpdateManager.parseGitHubReleaseJson(
            rawJson = releaseV594,
            currentVersionTag = NeliAppUpdateManager.getEffectiveInstalledVersionTag(context),
            installedApkSha256 = "0000base"
        )
        assertNotNull(parsed594)
        assertTrue("GitHub tag v5.9.4 must trigger mandatory update", parsed594!!.isNewUpdateAvailable)
        assertEquals("v5.9.4", parsed594.versionTag)

        // 2. User installs v5.9.4 (APK still has versionName=5.9.3/versionCode=593 inside!) -> MY_PACKAGE_REPLACED fires
        val prefs = context.getSharedPreferences("neli_app_update_prefs", Context.MODE_PRIVATE)
        prefs.edit()
            .putString("pending_update_tag", "v5.9.4")
            .putString("pending_update_asset_sha256", "1111aaaa")
            .commit()
        NeliPackageReplacedReceiver().onReceive(context, Intent(Intent.ACTION_MY_PACKAGE_REPLACED))

        // Device effective tag is now "v5.9.4" even though PackageManager versionName stayed 5.9.3!
        assertEquals("v5.9.4", NeliAppUpdateManager.getEffectiveInstalledVersionTag(context))

        // 3. Re-checking v5.9.4 must NEVER loop!
        val recheck594 = NeliAppUpdateManager.parseGitHubReleaseJson(
            rawJson = releaseV594,
            currentVersionTag = NeliAppUpdateManager.getEffectiveInstalledVersionTag(context),
            installedApkSha256 = "1111aaaa"
        )
        assertNotNull(recheck594)
        assertFalse("Installed GitHub tag v5.9.4 must NEVER loop", recheck594!!.isNewUpdateAvailable)

        // 4. Next GitHub tag v5.9.5 (still without touching build.gradle!) MUST trigger mandatory update!
        val releaseV595 = """
            {
              "tag_name": "v5.9.5",
              "name": "NeliPlay v5.9.5",
              "published_at": "2026-05-10T10:00:00Z",
              "assets": [
                {
                  "name": "Nelitv-release.apk",
                  "browser_download_url": "https://github.com/baynith1/Nelitv/releases/download/v5.9.5/Nelitv-release.apk",
                  "digest": "sha256:2222bbbb",
                  "updated_at": "2026-05-10T10:05:00Z"
                }
              ]
            }
        """.trimIndent()
        val parsed595 = NeliAppUpdateManager.parseGitHubReleaseJson(
            rawJson = releaseV595,
            currentVersionTag = NeliAppUpdateManager.getEffectiveInstalledVersionTag(context),
            installedApkSha256 = "1111aaaa"
        )
        assertNotNull(parsed595)
        assertTrue("Newer GitHub tag v5.9.5 must trigger update over installed v5.9.4", parsed595!!.isNewUpdateAvailable)
        assertEquals("v5.9.5", parsed595.versionTag)

        // 5. Custom non-numeric GitHub tag (e.g. "NeliPlay_Hotfix_May") with distinct SHA also triggers update!
        val customTagRelease = """
            {
              "tag_name": "NeliPlay_Hotfix_May",
              "name": "NeliPlay May Hotfix",
              "published_at": "2026-05-15T10:00:00Z",
              "assets": [
                {
                  "name": "Nelitv-release.apk",
                  "browser_download_url": "https://github.com/baynith1/Nelitv/releases/download/NeliPlay_Hotfix_May/Nelitv-release.apk",
                  "digest": "sha256:3333cccc",
                  "updated_at": "2026-05-15T10:05:00Z"
                }
              ]
            }
        """.trimIndent()
        val parsedCustom = NeliAppUpdateManager.parseGitHubReleaseJson(
            rawJson = customTagRelease,
            currentVersionTag = NeliAppUpdateManager.getEffectiveInstalledVersionTag(context),
            installedApkSha256 = "1111aaaa"
        )
        assertNotNull(parsedCustom)
        assertTrue("Custom GitHub tag with new APK SHA must trigger update", parsedCustom!!.isNewUpdateAvailable)
        assertEquals("NeliPlay_Hotfix_May", parsedCustom.versionTag)
    }

    @Test
    fun updateDownloadServiceNotificationHelpersRunSafely() {
        NeliAppUpdateDownloadService.ensureChannels(context)
        NeliAppUpdateDownloadService.showInstallReadyNotification(context, "v9.9.9")
        NeliAppUpdateDownloadService.cancelAllUpdateNotifications(context)
    }
}
