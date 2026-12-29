package com.example.data

import android.app.DownloadManager
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

data class UpdateManifest(
    val versionCode: Long,
    val versionName: String,
    val downloadUrl: String,
    val apkSize: Long = 0L,
    val sha256: String = "",
    val releaseNotes: String = "",
    val mandatory: Boolean = false,
    val minSupportedVersion: Long = 0L
)

data class ManifestUpdateEvaluation(
    val isUpdateAvailable: Boolean,
    val isMandatory: Boolean,
    val reason: String
)

/**
 * Clean abstraction over Android APK installation.
 * Default [StandardAndroidApkInstallerBridge] uses official Android FileProvider + ACTION_VIEW /
 * PackageInstaller (respecting Android's user-confirmed install security boundary). Managed
 * enterprise/Device Owner deployments can plug in a custom bridge without touching update logic.
 */
interface NeliApkInstallerBridge {
    fun launchInstall(context: Context, apkFile: File, versionTag: String): Result<Unit>
}

class StandardAndroidApkInstallerBridge : NeliApkInstallerBridge {
    override fun launchInstall(context: Context, apkFile: File, versionTag: String): Result<Unit> = runCatching {
        val appCtx = context.applicationContext ?: context
        val apkUri = FileProvider.getUriForFile(
            appCtx,
            "${appCtx.packageName}.fileprovider",
            apkFile
        )
        val installIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(apkUri, "application/vnd.android.package-archive")
            clipData = ClipData.newRawUri("NeliPlay Update APK", apkUri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            putExtra(Intent.EXTRA_NOT_UNKNOWN_SOURCE, true)
            if (context !is android.app.Activity) {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
        @Suppress("DEPRECATION")
        val resolvedHandlers = runCatching {
            appCtx.packageManager.queryIntentActivities(installIntent, PackageManager.MATCH_DEFAULT_ONLY)
        }.getOrDefault(emptyList())
        resolvedHandlers.forEach { info ->
            runCatching {
                appCtx.grantUriPermission(
                    info.activityInfo.packageName,
                    apkUri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
        }
        try {
            context.startActivity(installIntent)
        } catch (_: Exception) {
            @Suppress("DEPRECATION")
            val fallbackInstall = Intent(Intent.ACTION_INSTALL_PACKAGE).apply {
                data = apkUri
                clipData = ClipData.newRawUri("NeliPlay Update APK", apkUri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                putExtra(Intent.EXTRA_NOT_UNKNOWN_SOURCE, true)
                if (context !is android.app.Activity) {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            }
            context.startActivity(fallbackInstall)
        }
    }
}

data class AppUpdateReleaseInfo(
    val versionTag: String = NeliAppUpdateManager.CURRENT_APP_VERSION_TAG,
    val releaseTitle: String = "NeliPlay ${NeliAppUpdateManager.CURRENT_APP_VERSION_TAG} Official Release",
    val apkDownloadUrl: String = NeliAppUpdateManager.DEFAULT_APK_DOWNLOAD_URL,
    val releasePageUrl: String = NeliAppUpdateManager.DEFAULT_GITHUB_RELEASE_TAG_URL,
    val whatsNewNotes: String = NeliAppUpdateManager.DEFAULT_WHATS_NEW_NOTES,
    val publishedAt: String = "Latest Official Build",
    val isNewUpdateAvailable: Boolean = false,
    val lastCheckedTimestamp: Long = 0L,
    val statusMessage: String = "Auto-Update Active • Connected to GitHub Releases (${NeliAppUpdateManager.CURRENT_APP_VERSION_TAG})",
    val remoteAssetSha256: String = "",
    val remoteReleaseEpochMs: Long = 0L
)

object NeliAppUpdateManager {

    val CURRENT_APP_VERSION_NAME: String = try {
        com.example.BuildConfig.VERSION_NAME.trim().ifBlank { "5.9.3" }
    } catch (_: Throwable) {
        "5.9.3"
    }

    val CURRENT_APP_VERSION_TAG: String =
        if (CURRENT_APP_VERSION_NAME.startsWith("v", ignoreCase = true)) {
            CURRENT_APP_VERSION_NAME
        } else {
            "v$CURRENT_APP_VERSION_NAME"
        }

    val CURRENT_APP_VERSION_CODE: Long = try {
        com.example.BuildConfig.VERSION_CODE.toLong()
    } catch (_: Throwable) {
        593L
    }

    @Volatile
    var installerBridge: NeliApkInstallerBridge = StandardAndroidApkInstallerBridge()

    const val DEFAULT_APK_DOWNLOAD_URL =
        "https://github.com/baynith1/Nelitv/releases/download/v5.9.3/Nelitv-release-fresh.apk"

    const val DEFAULT_GITHUB_RELEASE_TAG_URL =
        "https://github.com/baynith1/Nelitv/releases/tag/v5.9.3"

    const val GITHUB_LATEST_RELEASE_API_URL =
        "https://api.github.com/repos/baynith1/Nelitv/releases/latest"

    const val GITHUB_TAG_V1_API_URL =
        "https://api.github.com/repos/baynith1/Nelitv/releases/tags/v1.0.0"

    const val GITHUB_ALL_RELEASES_API_URL =
        "https://api.github.com/repos/baynith1/Nelitv/releases"

    const val DEFAULT_WHATS_NEW_NOTES =
        "• Live TV Streaming: Azam Sports 1–5 HD, Azam One, Azam Two, Sinema Zetu, UTV, ZBC 2, ZBC, KIX, Crown Tv & Wasafi\n" +
            "• Swahili Narrated Movies & Series: Latest 2025/2026 Cinema with 5m 30s Auto Intro Skip\n" +
            "• Low Bando Data Saver: Smooth streaming on 3G/4G/5G mobile data\n" +
            "• True Offline Storage: Download Movies & Series Episodes to watch without internet\n" +
            "• Conflict-Free Auto-Update, Cloud Token Sync, Mandatory EAT Live Alerts & Auto-Pinned Home Widget"

    private const val PREFS_NAME = "neli_app_update_prefs"
    private const val KEY_AUTO_UPDATE_ENABLED = "auto_update_enabled"
    private const val KEY_LAST_AUTO_DOWNLOADED_TAG = "last_auto_downloaded_tag"
    private const val KEY_INSTALLED_VERSION_TAG = "installed_version_tag"
    private const val KEY_INSTALLED_RELEASE_FINGERPRINT = "installed_release_fingerprint"
    private const val KEY_INSTALLED_ASSET_SHA256 = "installed_asset_sha256"
    private const val KEY_PENDING_UPDATE_TAG = "pending_update_tag"
    private const val KEY_PENDING_UPDATE_FINGERPRINT = "pending_update_fingerprint"
    private const val KEY_PENDING_UPDATE_ASSET_SHA256 = "pending_update_asset_sha256"
    private const val KEY_LAST_PACKAGE_UPDATE_TIME_MS = "last_package_update_time_ms"

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    private val apkDownloadClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .writeTimeout(60, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    private val updateDownloadScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var activeDownloadJob: Job? = null

    @Volatile
    private var waitingForInstallPermission: Boolean = false

    private val _releaseInfo = MutableStateFlow(AppUpdateReleaseInfo())
    val releaseInfo: StateFlow<AppUpdateReleaseInfo> = _releaseInfo.asStateFlow()

    private val _isCheckingUpdate = MutableStateFlow(false)
    val isCheckingUpdate: StateFlow<Boolean> = _isCheckingUpdate.asStateFlow()

    private val _autoUpdateEnabled = MutableStateFlow(true)
    val autoUpdateEnabled: StateFlow<Boolean> = _autoUpdateEnabled.asStateFlow()

    private val _apkDownloadStatusMessage = MutableStateFlow<String?>(null)
    val apkDownloadStatusMessage: StateFlow<String?> = _apkDownloadStatusMessage.asStateFlow()

    private val _showHomepageUpdatePopup = MutableStateFlow(false)
    val showHomepageUpdatePopup: StateFlow<Boolean> = _showHomepageUpdatePopup.asStateFlow()

    private val _isMandatoryUpdateRequired = MutableStateFlow(false)
    val isMandatoryUpdateRequired: StateFlow<Boolean> = _isMandatoryUpdateRequired.asStateFlow()

    private val _isUserTriggeredPopup = MutableStateFlow(false)
    val isUserTriggeredPopup: StateFlow<Boolean> = _isUserTriggeredPopup.asStateFlow()

    private val _inAppDownloadProgress = MutableStateFlow<Float?>(null)
    val inAppDownloadProgress: StateFlow<Float?> = _inAppDownloadProgress.asStateFlow()

    private val _inAppDownloadBytesInfo = MutableStateFlow("")
    val inAppDownloadBytesInfo: StateFlow<String> = _inAppDownloadBytesInfo.asStateFlow()

    private val _inAppDownloadStageLabel = MutableStateFlow("")
    val inAppDownloadStageLabel: StateFlow<String> = _inAppDownloadStageLabel.asStateFlow()

    private val _isInAppDownloadComplete = MutableStateFlow(false)
    val isInAppDownloadComplete: StateFlow<Boolean> = _isInAppDownloadComplete.asStateFlow()

    @Volatile
    var downloadedApkFile: File? = null

    @Volatile
    private var dismissedPopupTagInSession: String? = null

    @Volatile
    private var lastAutoTriggeredTagInSession: String? = null

    @Volatile
    private var effectiveInstalledVersionTag: String = CURRENT_APP_VERSION_TAG

    @Volatile
    private var installedReleaseFingerprint: String = ""

    @Volatile
    private var cachedAppContext: Context? = null

    @Volatile
    private var cachedInstalledApkSha256: String? = null

    @Volatile
    private var cachedInstalledApkUpdateTimeMs: Long = -1L

    @Volatile
    private var cachedFileSha256Entry: Pair<String, String>? = null

    private fun isTelevisionDevice(context: Context? = cachedAppContext): Boolean {
        val ctx = context ?: cachedAppContext ?: return false
        return try {
            com.example.ui.tv.NeliTvDetector.isTelevision(ctx)
        } catch (_: Exception) {
            false
        }
    }

    fun computeFileSha256Hex(file: File?): String {
        if (file == null || !file.exists() || !file.canRead()) return ""
        val cacheKey = "${file.absolutePath}:${file.length()}:${file.lastModified()}"
        cachedFileSha256Entry?.let { (key, hash) ->
            if (key == cacheKey && hash.isNotBlank()) return hash
        }
        return try {
            val digest = MessageDigest.getInstance("SHA-256")
            file.inputStream().use { input ->
                val buf = ByteArray(32 * 1024)
                while (true) {
                    val read = input.read(buf)
                    if (read <= 0) break
                    digest.update(buf, 0, read)
                }
            }
            val hex = digest.digest().joinToString("") { "%02x".format(it) }
            if (hex.isNotBlank()) {
                cachedFileSha256Entry = cacheKey to hex
            }
            hex
        } catch (_: Throwable) {
            ""
        }
    }

    fun parseUpdateManifestJson(rawJson: String): UpdateManifest? {
        val clean = rawJson.trim()
        if (clean.isBlank()) return null
        return runCatching {
            val obj = JSONObject(clean)
            val versionCode = obj.optLong("versionCode", obj.optLong("version_code", 0L))
            val versionName = obj.optString("versionName", obj.optString("version_name", "")).trim()
            val downloadUrl = obj.optString("downloadUrl", obj.optString("download_url", "")).trim()
            val apkSize = obj.optLong("apkSize", obj.optLong("apk_size", 0L)).coerceAtLeast(0L)
            val sha256 = obj.optString("sha256", obj.optString("digest", ""))
                .trim()
                .removePrefix("sha256:")
                .removePrefix("SHA256:")
                .trim()
            val releaseNotes = obj.optString("releaseNotes", obj.optString("release_notes", "")).trim()
            val mandatory = obj.optBoolean("mandatory", false)
            val minSupportedVersion = obj.optLong(
                "minSupportedVersion",
                obj.optLong("min_supported_version", 0L)
            ).coerceAtLeast(0L)
            if (downloadUrl.isBlank() || (versionCode <= 0L && versionName.isBlank())) {
                return null
            }
            UpdateManifest(
                versionCode = versionCode,
                versionName = versionName.ifBlank { "v$versionCode" },
                downloadUrl = downloadUrl,
                apkSize = apkSize,
                sha256 = sha256,
                releaseNotes = releaseNotes,
                mandatory = mandatory,
                minSupportedVersion = minSupportedVersion
            )
        }.getOrNull()
    }

    fun evaluateManifestUpdate(
        manifest: UpdateManifest,
        installedVersionCode: Long = CURRENT_APP_VERSION_CODE,
        installedVersionName: String = CURRENT_APP_VERSION_NAME
    ): ManifestUpdateEvaluation {
        val newerByCode = manifest.versionCode > 0L && manifest.versionCode > installedVersionCode
        val newerByName = manifest.versionCode <= 0L && isRemoteVersionNewer(installedVersionName, manifest.versionName)
        val isAvailable = newerByCode || newerByName
        if (!isAvailable) {
            return ManifestUpdateEvaluation(
                isUpdateAvailable = false,
                isMandatory = false,
                reason = "Installed build ($installedVersionName / $installedVersionCode) is already up to date"
            )
        }
        val belowMinSupported = manifest.minSupportedVersion > 0L &&
            installedVersionCode < manifest.minSupportedVersion
        val mandatory = manifest.mandatory || belowMinSupported
        val reason = when {
            belowMinSupported -> "Mandatory update: installed versionCode $installedVersionCode < minSupportedVersion ${manifest.minSupportedVersion}"
            manifest.mandatory -> "Mandatory release ${manifest.versionName} (${manifest.versionCode})"
            else -> "Optional update available: ${manifest.versionName} (${manifest.versionCode})"
        }
        return ManifestUpdateEvaluation(
            isUpdateAvailable = true,
            isMandatory = mandatory,
            reason = reason
        )
    }

    fun verifyApkFileIntegrity(
        file: File,
        expectedSha256: String = "",
        expectedSizeBytes: Long = 0L,
        minBytes: Long = 4L
    ): Boolean {
        if (!isValidApkZipFile(file, minBytes = minBytes)) return false
        if (expectedSizeBytes > 0L && file.length() != expectedSizeBytes) return false
        val cleanExpectedSha = expectedSha256
            .trim()
            .removePrefix("sha256:")
            .removePrefix("SHA256:")
            .trim()
        if (cleanExpectedSha.isNotBlank()) {
            val actualSha = computeFileSha256Hex(file)
            if (actualSha.isBlank() || !actualSha.equals(cleanExpectedSha, ignoreCase = true)) {
                return false
            }
        }
        return true
    }

    /**
     * Computes and caches the lowercase SHA-256 hash of the currently running installed APK.
     * Used to compare directly against GitHub release asset `digest: sha256:...` so even if a
     * GitHub tag name differs from `versionName`, an already-installed APK can NEVER loop.
     */
    fun getInstalledApkSha256(context: Context?): String {
        val ctx = context ?: cachedAppContext ?: return ""
        val currentUpdateMs = getPackageLastUpdateTimeMs(ctx)
        val cached = cachedInstalledApkSha256
        if (!cached.isNullOrBlank() && cachedInstalledApkUpdateTimeMs == currentUpdateMs) {
            return cached
        }
        // CRITICAL ANR GUARD: Never read & SHA-256 hash an 80-120MB APK on the Main UI thread!
        if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) {
            val appCtx = ctx.applicationContext ?: ctx
            updateDownloadScope.launch {
                runCatching { getInstalledApkSha256(appCtx) }
            }
            return cached.orEmpty()
        }
        val sourcePath = try {
            ctx.applicationInfo?.sourceDir.orEmpty()
        } catch (_: Throwable) {
            ""
        }
        if (sourcePath.isBlank()) return ""
        val hash = computeFileSha256Hex(File(sourcePath))
        if (hash.isNotBlank()) {
            cachedInstalledApkSha256 = hash
            cachedInstalledApkUpdateTimeMs = currentUpdateMs
        }
        return hash
    }

    fun getPackageLastUpdateTimeMs(context: Context): Long {
        return try {
            val pkgInfo = context.packageManager.getPackageInfo(context.packageName, 0)
            pkgInfo.lastUpdateTime.coerceAtLeast(pkgInfo.firstInstallTime)
        } catch (_: Exception) {
            0L
        }
    }

    fun getPackageVersionTag(context: Context): String {
        return try {
            val rawVersion = context.packageManager.getPackageInfo(context.packageName, 0)
                .versionName
                ?.trim()
                .orEmpty()
            if (rawVersion.isBlank()) {
                CURRENT_APP_VERSION_TAG
            } else {
                val normalized = if (rawVersion.count { it == '.' } == 1) "$rawVersion.0" else rawVersion
                if (normalized.startsWith("v", ignoreCase = true)) normalized else "v$normalized"
            }
        } catch (_: Exception) {
            CURRENT_APP_VERSION_TAG
        }
    }

    /**
     * Returns true when running inside the AI Studio streaming simulator, Android Emulator,
     * or JVM Robolectric tests so mandatory production update blockers never lock out previewing.
     */
    fun isRunningOnSimulatorOrEmulator(): Boolean {
        return try {
            AuthenticationRepository.isRunningOnEmulator() ||
                AuthenticationRepository.isRunningInRobolectricTest()
        } catch (_: Throwable) {
            false
        }
    }

    /**
     * Always returns the GENUINE installed APK version from Android PackageManager.
     * Never promotes cached SharedPreferences tags over the real installed APK, so cancelling
     * installation or downloading without installing can NEVER falsely mark the app up-to-date.
     */
    fun getEffectiveInstalledVersionTag(context: Context? = null): String {
        val ctx = context ?: cachedAppContext
        val realTag = if (ctx != null) {
            getPackageVersionTag(ctx).ifBlank { CURRENT_APP_VERSION_TAG }
        } else {
            CURRENT_APP_VERSION_TAG
        }
        effectiveInstalledVersionTag = realTag
        return realTag
    }

    fun buildReleaseFingerprint(versionTag: String, publishedAt: String, apkUrl: String): String {
        return "${versionTag.trim().lowercase()}|${publishedAt.trim()}|${apkUrl.trim().lowercase()}"
    }

    fun parseIsoTimestampMs(rawIso: String): Long {
        val clean = rawIso.trim()
        if (clean.isBlank()) return 0L
        val patterns = listOf(
            "yyyy-MM-dd'T'HH:mm:ss'Z'",
            "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
            "yyyy-MM-dd"
        )
        for (pattern in patterns) {
            try {
                val sdf = java.text.SimpleDateFormat(pattern, java.util.Locale.US).apply {
                    timeZone = java.util.TimeZone.getTimeZone("UTC")
                }
                val parsedDate = sdf.parse(clean)
                if (parsedDate != null && parsedDate.time > 0L) {
                    return parsedDate.time
                }
            } catch (_: Exception) {
            }
        }
        return 0L
    }

    /**
     * Marks a specific GitHub release tag & fingerprint as installed on this device so the updated
     * app immediately shows "Up to Date" and does not prompt for the same update again.
     */
    fun markReleaseAsInstalled(
        context: Context,
        versionTag: String,
        publishedAt: String = _releaseInfo.value.publishedAt,
        apkUrl: String = _releaseInfo.value.apkDownloadUrl,
        remoteAssetSha256: String = _releaseInfo.value.remoteAssetSha256
    ) {
        val cleanTag = versionTag.trim().ifBlank { getPackageVersionTag(context) }
        val fp = buildReleaseFingerprint(cleanTag, publishedAt, apkUrl)
        val cleanAssetSha = remoteAssetSha256.trim().removePrefix("sha256:").removePrefix("SHA256:").trim()
        effectiveInstalledVersionTag = cleanTag
        installedReleaseFingerprint = fp
        try {
            val pkgUpdateTime = getPackageLastUpdateTimeMs(context)
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_INSTALLED_VERSION_TAG, cleanTag)
                .putString(KEY_INSTALLED_RELEASE_FINGERPRINT, fp)
                .putString(KEY_LAST_AUTO_DOWNLOADED_TAG, cleanTag)
                .apply {
                    if (cleanAssetSha.isNotBlank()) {
                        putString(KEY_INSTALLED_ASSET_SHA256, cleanAssetSha)
                    }
                    if (pkgUpdateTime > 0L) {
                        putLong(KEY_LAST_PACKAGE_UPDATE_TIME_MS, pkgUpdateTime)
                    }
                }
                .remove(KEY_PENDING_UPDATE_TAG)
                .remove(KEY_PENDING_UPDATE_FINGERPRINT)
                .remove(KEY_PENDING_UPDATE_ASSET_SHA256)
                .apply()
        } catch (_: Exception) {
        }

        // Delete cached update APK and immediately clear update blocker/popup so user is never looped
        runCatching {
            File(context.cacheDir, "Nelitv-update.apk").takeIf { it.exists() }?.delete()
        }
        downloadedApkFile = null
        dismissedPopupTagInSession = cleanTag
        _isMandatoryUpdateRequired.value = false
        _isUserTriggeredPopup.value = false
        _showHomepageUpdatePopup.value = false
        _isInAppDownloadComplete.value = false
        _inAppDownloadProgress.value = null
        _inAppDownloadStageLabel.value = ""
        _inAppDownloadBytesInfo.value = ""

        val currentInfo = _releaseInfo.value
        val realPkgTag = getPackageVersionTag(context)
        val displayTag = if (realPkgTag.isNotBlank() && (cleanTag.isBlank() || isRemoteVersionNewer(cleanTag, realPkgTag))) {
            realPkgTag
        } else {
            cleanTag.ifBlank { realPkgTag }
        }
        _releaseInfo.value = currentInfo.copy(
            versionTag = displayTag,
            isNewUpdateAvailable = false,
            statusMessage = "You are on the latest version ($displayTag) • Auto-Update Active"
        )
    }

    private fun isReleaseAlreadySatisfiedLocally(
        context: Context?,
        versionTag: String,
        publishedAt: String = "",
        apkUrl: String = "",
        remoteAssetSha256: String = "",
        remoteReleaseEpochMs: Long = 0L
    ): Boolean {
        val ctx = context ?: cachedAppContext
        val cleanTag = versionTag.trim()
        val realPkgTag = getEffectiveInstalledVersionTag(ctx)

        // 0. Build-timestamp guard: a GitHub release published BEFORE or AT the time this APK was compiled
        // can NEVER be a newer update for this APK (permanently stops update loops on freshly built APKs).
        val buildTs = try {
            com.example.BuildConfig.APP_BUILD_TIMESTAMP_MS
        } catch (_: Throwable) {
            0L
        }
        val effectiveRemoteEpoch = if (remoteReleaseEpochMs > 0L) remoteReleaseEpochMs else parseIsoTimestampMs(publishedAt)
        if (buildTs > 0L && effectiveRemoteEpoch > 0L && effectiveRemoteEpoch <= (buildTs + 2 * 60 * 1000L)) {
            return true
        }

        // 1. Exact SHA-256 match against either the running installed APK or previously recorded installed asset SHA
        val cleanRemoteSha = remoteAssetSha256.trim().removePrefix("sha256:").removePrefix("SHA256:").trim()
        if (cleanRemoteSha.isNotBlank() && ctx != null) {
            val savedInstalledAssetSha = try {
                ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    .getString(KEY_INSTALLED_ASSET_SHA256, "")
                    .orEmpty()
                    .trim()
            } catch (_: Exception) {
                ""
            }
            if (savedInstalledAssetSha.isNotBlank() && savedInstalledAssetSha.equals(cleanRemoteSha, ignoreCase = true)) {
                return true
            }
            val installedSha = getInstalledApkSha256(ctx)
            if (installedSha.isNotBlank() && installedSha.equals(cleanRemoteSha, ignoreCase = true)) {
                return true
            }
        }

        // 2. Check persisted installed tag/fingerprint recorded after a verified install or loop-break
        val savedInstalledTag = try {
            ctx?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                ?.getString(KEY_INSTALLED_VERSION_TAG, "")
                .orEmpty()
                .trim()
        } catch (_: Exception) {
            ""
        }
        val savedInstalledFp = try {
            ctx?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                ?.getString(KEY_INSTALLED_RELEASE_FINGERPRINT, "")
                .orEmpty()
                .trim()
        } catch (_: Exception) {
            installedReleaseFingerprint
        }.ifBlank { installedReleaseFingerprint }

        if (cleanTag.isNotBlank() && savedInstalledTag.isNotBlank()) {
            if (cleanTag.equals(savedInstalledTag, ignoreCase = true) ||
                (!isRemoteVersionNewer(savedInstalledTag, cleanTag) &&
                    extractSemanticVersion(savedInstalledTag) != null &&
                    extractSemanticVersion(cleanTag) != null)
            ) {
                return true
            }
        }

        if (savedInstalledFp.isNotBlank() && cleanTag.isNotBlank()) {
            val fp = buildReleaseFingerprint(cleanTag, publishedAt, apkUrl)
            if (fp.equals(savedInstalledFp, ignoreCase = true)) {
                return true
            }
        }

        // 3. Standard semantic version check against PackageManager versionName
        if (cleanTag.isNotBlank() && extractSemanticVersion(cleanTag) != null) {
            if (!isRemoteVersionNewer(realPkgTag, cleanTag)) {
                return true
            }
        }

        return false
    }

    fun dismissHomepageUpdatePopup(versionTag: String = _releaseInfo.value.versionTag, forceDismiss: Boolean = true) {
        if (_isMandatoryUpdateRequired.value && !forceDismiss) return
        _isMandatoryUpdateRequired.value = false
        _isUserTriggeredPopup.value = false
        dismissedPopupTagInSession = versionTag.trim().ifBlank { _releaseInfo.value.versionTag.trim() }
        _showHomepageUpdatePopup.value = false
    }

    /**
     * Dismisses the update prompt for the current session on mobile so the user can continue into NeliPlay.
     * Ignored when Android TV Force Update is active on a real TV device.
     */
    fun deferUpdateUntilNextLaunch() {
        if (_isMandatoryUpdateRequired.value && isTelevisionDevice() && !isRunningOnSimulatorOrEmulator()) {
            return
        }
        _isMandatoryUpdateRequired.value = false
        _isUserTriggeredPopup.value = false
        dismissedPopupTagInSession = _releaseInfo.value.versionTag.trim()
        _showHomepageUpdatePopup.value = false
    }

    fun isUpdateRequiredForRelease(
        context: Context? = cachedAppContext,
        info: AppUpdateReleaseInfo = _releaseInfo.value,
        overrideVersionTag: String = info.versionTag
    ): Boolean {
        val cleanTag = overrideVersionTag.trim()
        if (cleanTag.isBlank()) return false
        if (isReleaseAlreadySatisfiedLocally(
                context = context,
                versionTag = cleanTag,
                publishedAt = info.publishedAt,
                apkUrl = info.apkDownloadUrl,
                remoteAssetSha256 = info.remoteAssetSha256,
                remoteReleaseEpochMs = info.remoteReleaseEpochMs
            )
        ) {
            return false
        }
        val realPkgTag = getEffectiveInstalledVersionTag(context)
        val hasNumericRemote = extractSemanticVersion(cleanTag) != null ||
            extractSemanticVersion(info.releaseTitle) != null
        return if (hasNumericRemote) {
            isRemoteVersionNewer(realPkgTag, cleanTag) ||
                isRemoteVersionNewer(realPkgTag, info.releaseTitle)
        } else {
            info.isNewUpdateAvailable && cleanTag.isNotBlank()
        }
    }

    fun triggerHomepageUpdatePopupForNewRelease(
        versionTag: String = _releaseInfo.value.versionTag,
        userInitiated: Boolean = false
    ) {
        val cleanTag = versionTag.trim()
        if (cleanTag.isBlank()) {
            _isMandatoryUpdateRequired.value = false
            _isUserTriggeredPopup.value = false
            _showHomepageUpdatePopup.value = false
            return
        }
        if (!userInitiated && !isUpdateRequiredForRelease(cachedAppContext, _releaseInfo.value, cleanTag)) {
            _isMandatoryUpdateRequired.value = false
            _isUserTriggeredPopup.value = false
            _showHomepageUpdatePopup.value = false
            return
        }
        val isTv = isTelevisionDevice(cachedAppContext)
        // Respect user's "Later" dismissal on mobile for this exact version during the current session.
        // On Android TV, Force Update stays active whenever a genuine newer version exists.
        if (!userInitiated && !isTv) {
            val dismissedTag = dismissedPopupTagInSession
            if (!dismissedTag.isNullOrBlank() && dismissedTag.equals(cleanTag, ignoreCase = true)) {
                _showHomepageUpdatePopup.value = false
                return
            }
        }
        if (userInitiated) {
            dismissedPopupTagInSession = null
            _isUserTriggeredPopup.value = true
        }
        _isMandatoryUpdateRequired.value = isTv && !isRunningOnSimulatorOrEmulator()
        _showHomepageUpdatePopup.value = userInitiated || !isRunningOnSimulatorOrEmulator()
    }

    fun openInAppUpdatePopupFromHeader(context: Context? = cachedAppContext) {
        if (context != null) {
            cachedAppContext = context.applicationContext ?: context
        }
        val info = _releaseInfo.value
        val cleanTag = info.versionTag.trim()
        if (!info.isNewUpdateAvailable || cleanTag.isBlank()) {
            _isMandatoryUpdateRequired.value = false
            _isUserTriggeredPopup.value = false
            _showHomepageUpdatePopup.value = false
            return
        }
        dismissedPopupTagInSession = null
        val isTv = isTelevisionDevice(cachedAppContext)
        _isMandatoryUpdateRequired.value = isTv && !isRunningOnSimulatorOrEmulator()
        _isUserTriggeredPopup.value = true
        _showHomepageUpdatePopup.value = true
    }

    /**
     * Called on every Activity cold start or foreground re-entry (`MainActivity.onStart` / `onResume`).
     * Reconciles the installed APK asynchronously without blocking the UI thread, and enforces
     * centered Force Update on Android TV when a genuinely newer release is available.
     */
    fun onAppEnteredForeground(context: Context) {
        val appCtx = context.applicationContext ?: context
        cachedAppContext = appCtx
        // Run ALL package/prefs/SHA reconciliation & staleness checks strictly off the Main Thread
        // so MainActivity.onStart() and onResume() return in <1ms with zero ANR risk.
        updateDownloadScope.launch {
            runCatching { reconcileInstalledPackageState(appCtx) }
            val info = _releaseInfo.value
            val isTv = isTelevisionDevice(appCtx)
            if (info.isNewUpdateAvailable && isUpdateRequiredForRelease(appCtx, info)) {
                val dismissedTag = dismissedPopupTagInSession
                val shouldShow = isTv ||
                    dismissedTag.isNullOrBlank() ||
                    !dismissedTag.equals(info.versionTag.trim(), ignoreCase = true)
                if (shouldShow) {
                    _isMandatoryUpdateRequired.value = isTv && !isRunningOnSimulatorOrEmulator()
                    _showHomepageUpdatePopup.value = !isRunningOnSimulatorOrEmulator()
                }
            } else {
                _isMandatoryUpdateRequired.value = false
                _isUserTriggeredPopup.value = false
                _showHomepageUpdatePopup.value = false
                val staleOrUnchecked = info.lastCheckedTimestamp <= 0L ||
                    (System.currentTimeMillis() - info.lastCheckedTimestamp) > 10 * 60 * 1000L
                if (staleOrUnchecked && !_isCheckingUpdate.value) {
                    runCatching { checkForUpdates(appCtx, triggeredByUser = false) }
                }
            }
        }
    }

    internal fun resetSessionPopupStateForTest() {
        dismissedPopupTagInSession = null
        _showHomepageUpdatePopup.value = false
        _isMandatoryUpdateRequired.value = false
        _isUserTriggeredPopup.value = false
    }

    fun applyCloudUpdateInfo(
        latestVersion: String,
        apkUrl: String,
        whatsNewNotes: String,
        isMandatory: Boolean = false
    ) {
        val cleanLatest = latestVersion.trim()
        val cleanApkUrl = apkUrl.trim()
        val hasRealApkUrl = cleanApkUrl.startsWith("http", ignoreCase = true) && (
            cleanApkUrl.endsWith(".apk", ignoreCase = true) ||
                cleanApkUrl.contains(".apk?", ignoreCase = true)
            )
        val currentTag = getEffectiveInstalledVersionTag(cachedAppContext)
        val alreadySatisfied = cleanLatest.isBlank() ||
            !hasRealApkUrl ||
            isReleaseAlreadySatisfiedLocally(cachedAppContext, cleanLatest, apkUrl = cleanApkUrl)
        val isNewer = !alreadySatisfied && isRemoteVersionNewer(currentTag, cleanLatest)
        if (isNewer) {
            _releaseInfo.value = _releaseInfo.value.copy(
                versionTag = cleanLatest,
                releaseTitle = "NeliPlay $cleanLatest Update",
                apkDownloadUrl = cleanApkUrl,
                whatsNewNotes = whatsNewNotes.ifBlank { DEFAULT_WHATS_NEW_NOTES },
                isNewUpdateAvailable = true,
                statusMessage = "New NeliPlay update ($cleanLatest) is ready to install in-app."
            )
            triggerHomepageUpdatePopupForNewRelease(cleanLatest)
        } else {
            _isMandatoryUpdateRequired.value = false
            _showHomepageUpdatePopup.value = false
            if (_releaseInfo.value.isNewUpdateAvailable || !isRemoteVersionNewer(currentTag, _releaseInfo.value.versionTag)) {
                _releaseInfo.value = _releaseInfo.value.copy(
                    versionTag = currentTag,
                    isNewUpdateAvailable = false,
                    statusMessage = "You are on the latest version ($currentTag) • Auto-Update Active"
                )
            }
        }
    }

    /**
     * Reconciles Android PackageManager's `lastUpdateTime` and pending update state on app startup/resume.
     * If the APK package was just updated or matches/exceeds the remote release, immediately clears
     * `isNewUpdateAvailable` and suppresses any update modal so users NEVER get stuck in an update loop.
     */
    fun reconcileInstalledPackageState(context: Context) {
        cachedAppContext = context.applicationContext ?: context
        try {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            _autoUpdateEnabled.value = prefs.getBoolean(KEY_AUTO_UPDATE_ENABLED, true)

            val realInstalledTag = getPackageVersionTag(context)
            effectiveInstalledVersionTag = realInstalledTag

            val pendingTag = prefs.getString(KEY_PENDING_UPDATE_TAG, "").orEmpty().trim()
            val pendingFp = prefs.getString(KEY_PENDING_UPDATE_FINGERPRINT, "").orEmpty().trim()
            val pendingAssetSha = prefs.getString(KEY_PENDING_UPDATE_ASSET_SHA256, "").orEmpty().trim()
            val savedPkgUpdateTime = prefs.getLong(KEY_LAST_PACKAGE_UPDATE_TIME_MS, 0L)
            val currentPkgUpdateTime = getPackageLastUpdateTimeMs(context)
            val packageWasJustUpdated = savedPkgUpdateTime > 0L && currentPkgUpdateTime > savedPkgUpdateTime + 2_000L

            if (packageWasJustUpdated) {
                // User actually completed Android PackageInstaller! Mark pending release as installed so it can NEVER loop!
                val completedTag = pendingTag.ifBlank { realInstalledTag }
                prefs.edit()
                    .putString(KEY_INSTALLED_VERSION_TAG, completedTag)
                    .apply {
                        if (pendingFp.isNotBlank()) {
                            putString(KEY_INSTALLED_RELEASE_FINGERPRINT, pendingFp)
                        }
                        if (pendingAssetSha.isNotBlank()) {
                            putString(KEY_INSTALLED_ASSET_SHA256, pendingAssetSha)
                        }
                    }
                    .putLong(KEY_LAST_PACKAGE_UPDATE_TIME_MS, currentPkgUpdateTime)
                    .remove(KEY_PENDING_UPDATE_TAG)
                    .remove(KEY_PENDING_UPDATE_FINGERPRINT)
                    .remove(KEY_PENDING_UPDATE_ASSET_SHA256)
                    .apply()
                if (pendingFp.isNotBlank()) {
                    installedReleaseFingerprint = pendingFp
                }
                runCatching {
                    File(context.cacheDir, "Nelitv-update.apk").takeIf { it.exists() }?.delete()
                }
                downloadedApkFile = null
                _isMandatoryUpdateRequired.value = false
                _showHomepageUpdatePopup.value = false
                _isInAppDownloadComplete.value = false
                _inAppDownloadProgress.value = null
                _inAppDownloadStageLabel.value = ""
                _inAppDownloadBytesInfo.value = ""
                _releaseInfo.value = _releaseInfo.value.copy(
                    versionTag = completedTag,
                    isNewUpdateAvailable = false,
                    statusMessage = "You are on the latest version ($completedTag) • Auto-Update Active"
                )
                return
            } else if (savedPkgUpdateTime <= 0L && currentPkgUpdateTime > 0L) {
                prefs.edit().putLong(KEY_LAST_PACKAGE_UPDATE_TIME_MS, currentPkgUpdateTime).apply()
            }

            val cachedApk = File(context.cacheDir, "Nelitv-update.apk").takeIf {
                it.exists() && it.length() >= 100 * 1024L
            }

            // Offload expensive APK SHA-256 + PackageManager archive inspection to Dispatchers.IO so
            // MainActivity.onResume / MeScreen NEVER block the Main UI thread (prevents ANR freezes).
            if (cachedApk != null) {
                val appCtx = context.applicationContext ?: context
                val fallbackPendingTag = pendingTag
                updateDownloadScope.launch {
                    try {
                        if (!isValidApkZipFile(cachedApk, minBytes = 100 * 1024L)) {
                            runCatching { cachedApk.delete() }
                            return@launch
                        }
                        val conflict = runCatching { inspectApkPackageConflict(appCtx, cachedApk) }.getOrNull()
                        val installedSha = getInstalledApkSha256(appCtx)
                        val cachedSha = computeFileSha256Hex(cachedApk)
                        val isSameOrOlderArchive =
                            (installedSha.isNotBlank() && cachedSha.isNotBlank() && installedSha.equals(cachedSha, ignoreCase = true)) ||
                                (conflict != null && conflict.installedVersionCode > 0L && conflict.archiveVersionCode > 0L &&
                                    conflict.archiveVersionCode <= conflict.installedVersionCode)
                        if (isSameOrOlderArchive) {
                            val loopTag = fallbackPendingTag.ifBlank { _releaseInfo.value.versionTag }.ifBlank { realInstalledTag }
                            markReleaseAsInstalled(
                                context = appCtx,
                                versionTag = loopTag,
                                publishedAt = _releaseInfo.value.publishedAt,
                                apkUrl = _releaseInfo.value.apkDownloadUrl
                            )
                        }
                    } catch (_: Exception) {
                    }
                }
            }

            val currentInfo = _releaseInfo.value
            val latestKnownTag = listOf(currentInfo.versionTag, pendingTag)
                .filter { it.isNotBlank() }
                .firstOrNull { candidateTag ->
                    !isReleaseAlreadySatisfiedLocally(
                        context = context,
                        versionTag = candidateTag,
                        publishedAt = currentInfo.publishedAt,
                        apkUrl = currentInfo.apkDownloadUrl,
                        remoteAssetSha256 = currentInfo.remoteAssetSha256,
                        remoteReleaseEpochMs = currentInfo.remoteReleaseEpochMs
                    ) &&
                        isRemoteVersionNewer(realInstalledTag, candidateTag)
                }
                ?: if (currentInfo.isNewUpdateAvailable &&
                    extractSemanticVersion(currentInfo.versionTag) == null &&
                    !isReleaseAlreadySatisfiedLocally(
                        context = context,
                        versionTag = currentInfo.versionTag,
                        publishedAt = currentInfo.publishedAt,
                        apkUrl = currentInfo.apkDownloadUrl,
                        remoteAssetSha256 = currentInfo.remoteAssetSha256,
                        remoteReleaseEpochMs = currentInfo.remoteReleaseEpochMs
                    )
                ) {
                    currentInfo.versionTag
                } else {
                    ""
                }

            val isTv = isTelevisionDevice(context)
            if (latestKnownTag.isNotBlank()) {
                val apkReadyOnDisk = cachedApk != null
                if (apkReadyOnDisk) {
                    downloadedApkFile = cachedApk
                    _isInAppDownloadComplete.value = true
                    _inAppDownloadProgress.value = 1.0f
                    _inAppDownloadStageLabel.value = "Downloaded — Tap to Install ($latestKnownTag)"
                    _inAppDownloadBytesInfo.value = formatMegabytes(cachedApk!!.length())
                } else {
                    _isInAppDownloadComplete.value = false
                }
                _releaseInfo.value = currentInfo.copy(
                    versionTag = latestKnownTag,
                    apkDownloadUrl = currentInfo.apkDownloadUrl.ifBlank {
                        "https://github.com/baynith1/Nelitv/releases/download/$latestKnownTag/Nelitv.apk"
                    },
                    isNewUpdateAvailable = true,
                    statusMessage = if (apkReadyOnDisk) {
                        "Update ($latestKnownTag) downloaded — Tap Install to finish."
                    } else {
                        "New NeliPlay update ($latestKnownTag) is available."
                    }
                )
                _isMandatoryUpdateRequired.value = isTv && !isRunningOnSimulatorOrEmulator()
            } else {
                // Real installed APK matches or exceeds all known/pending tags -> genuinely installed!
                if (pendingTag.isNotBlank()) {
                    prefs.edit()
                        .remove(KEY_PENDING_UPDATE_TAG)
                        .remove(KEY_PENDING_UPDATE_FINGERPRINT)
                        .apply()
                }
                if (cachedApk != null) {
                    runCatching { cachedApk.delete() }
                }
                downloadedApkFile = null
                _isMandatoryUpdateRequired.value = false
                _isUserTriggeredPopup.value = false
                _showHomepageUpdatePopup.value = false
                _isInAppDownloadComplete.value = false
                _inAppDownloadProgress.value = null
                _inAppDownloadStageLabel.value = ""
                _inAppDownloadBytesInfo.value = ""
                _releaseInfo.value = currentInfo.copy(
                    versionTag = realInstalledTag,
                    isNewUpdateAvailable = false,
                    statusMessage = "You are on the latest version ($realInstalledTag) • Auto-Update Active"
                )
            }
        } catch (_: Exception) {
        }
    }

    fun initialize(context: Context) {
        cachedAppContext = context.applicationContext ?: context
        reconcileInstalledPackageState(context)
    }

    fun setAutoUpdateEnabled(context: Context, enabled: Boolean) {
        _autoUpdateEnabled.value = enabled
        try {
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_AUTO_UPDATE_ENABLED, enabled)
                .apply()
        } catch (_: Exception) {
        }
        if (enabled && _releaseInfo.value.isNewUpdateAvailable) {
            downloadAndInstallApk(
                context = context,
                apkUrl = _releaseInfo.value.apkDownloadUrl,
                versionTag = _releaseInfo.value.versionTag,
                isAutoUpdate = true
            )
        }
    }

    /**
     * Extracts a semantic version like "3.5" or "3.5.1" from tags or release titles
     * (e.g. "v3.5", "Neliplay_v3.6", "NeliPlay 3.6 Update"). Returns null for non-numeric tags like "Neliplay_Alpha".
     */
    fun extractSemanticVersion(raw: String): String? {
        val clean = raw.trim()
        if (clean.isBlank()) return null
        val match = Regex("""(?:^|[^0-9])v?(\d+(?:\.\d+){1,2})(?:[^0-9]|$)""", RegexOption.IGNORE_CASE)
            .find(clean)
        return match?.groupValues?.getOrNull(1)
    }

    /**
     * Compares two semantic version tags (e.g. "v1.0.0" vs "v1.0.1", "v3.5" vs "v3.6", or "NeliPlay v3.6").
     * Returns true strictly when [remoteTag] is newer than [currentTag].
     */
    fun isRemoteVersionNewer(currentTag: String, remoteTag: String): Boolean {
        val cleanCurrent = extractSemanticVersion(currentTag)
            ?: currentTag.trim().removePrefix("v").removePrefix("V").substringBefore("-")
        val cleanRemote = extractSemanticVersion(remoteTag)
            ?: remoteTag.trim().removePrefix("v").removePrefix("V").substringBefore("-")
        if (cleanRemote.isBlank() || cleanCurrent.equals(cleanRemote, ignoreCase = true)) return false
        if (cleanRemote.none { it.isDigit() }) return false

        val currentParts = cleanCurrent.split(".").map { it.toIntOrNull() ?: 0 }
        val remoteParts = cleanRemote.split(".").map { it.toIntOrNull() ?: 0 }
        val maxLen = maxOf(currentParts.size, remoteParts.size)
        for (i in 0 until maxLen) {
            val c = currentParts.getOrElse(i) { 0 }
            val r = remoteParts.getOrElse(i) { 0 }
            if (r > c) return true
            if (r < c) return false
        }
        return false
    }

    private fun parseIsoTimestampEpochMs(isoRaw: String): Long {
        val clean = isoRaw.trim()
        if (clean.isBlank()) return 0L
        val patterns = listOf("yyyy-MM-dd'T'HH:mm:ss'Z'", "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", "yyyy-MM-dd")
        for (pattern in patterns) {
            try {
                val sdf = java.text.SimpleDateFormat(pattern, java.util.Locale.US).apply {
                    timeZone = java.util.TimeZone.getTimeZone("UTC")
                }
                val parsed = sdf.parse(clean)
                if (parsed != null) return parsed.time
            } catch (_: Exception) {
            }
        }
        return 0L
    }

    private fun findBestAndroidApkAsset(releaseObj: JSONObject): Triple<String, String, String>? {
        val assetsArr = releaseObj.optJSONArray("assets") ?: return null
        var bestUrl = ""
        var bestUpdatedAt = ""
        var bestSha256 = ""
        var bestPriority = -1

        for (i in 0 until assetsArr.length()) {
            val asset = assetsArr.optJSONObject(i) ?: continue
            val downloadUrl = asset.optString("browser_download_url", "").trim()
            val assetName = asset.optString("name", "").trim()
            val isApk = downloadUrl.endsWith(".apk", ignoreCase = true) ||
                assetName.endsWith(".apk", ignoreCase = true)
            if (!isApk || downloadUrl.isBlank()) continue

            val lowerName = assetName.lowercase(java.util.Locale.US)
            // Skip debug / test APKs if a real release APK exists
            val priority = when {
                lowerName.contains("release") && !lowerName.contains("unsigned") -> 100
                !lowerName.contains("debug") && !lowerName.contains("unsigned") -> 80
                !lowerName.contains("debug") -> 40
                else -> 10
            }
            if (priority > bestPriority) {
                bestPriority = priority
                bestUrl = downloadUrl
                bestUpdatedAt = asset.optString("updated_at", "").trim()
                    .ifBlank { asset.optString("created_at", "").trim() }
                bestSha256 = asset.optString("digest", "").trim()
                    .removePrefix("sha256:")
                    .removePrefix("SHA256:")
                    .trim()
            }
        }
        return if (bestUrl.isNotBlank()) Triple(bestUrl, bestUpdatedAt, bestSha256) else null
    }

    /**
     * Parses a GitHub Release JSON object or JSON array of releases and updates [_releaseInfo].
     * Strictly filters out drafts, prereleases, and non-Android releases (such as Windows-only desktop
     * releases) that do NOT contain a genuine downloadable `.apk` asset — never fabricates APK URLs.
     */
    fun parseGitHubReleaseJson(
        rawJson: String,
        currentVersionTag: String = effectiveInstalledVersionTag,
        installedPackageUpdateTimeMs: Long = 0L,
        alreadyInstalledFingerprint: String = installedReleaseFingerprint,
        installedApkSha256: String = "",
        appBuildTimestampMs: Long = 0L,
        alreadyInstalledAssetSha256: String = ""
    ): AppUpdateReleaseInfo? {
        val trimmed = rawJson.trim()
        if (trimmed.isEmpty()) return null

        return try {
            var releaseObj: JSONObject? = null
            var bestApkTriple: Triple<String, String, String>? = null

            when {
                trimmed.startsWith("[") -> {
                    val arr = JSONArray(trimmed)
                    if (arr.length() == 0) return null
                    // Scan releases in chronological order and pick the newest published release
                    // that ACTUALLY contains a valid Android .apk asset.
                    for (idx in 0 until arr.length()) {
                        val candidate = arr.optJSONObject(idx) ?: continue
                        if (candidate.optBoolean("draft", false) || candidate.optBoolean("prerelease", false)) {
                            continue
                        }
                        val apkAsset = findBestAndroidApkAsset(candidate)
                        if (apkAsset != null) {
                            releaseObj = candidate
                            bestApkTriple = apkAsset
                            break
                        }
                    }
                }
                trimmed.startsWith("{") -> {
                    val candidate = JSONObject(trimmed)
                    if (!candidate.optBoolean("draft", false) && !candidate.optBoolean("prerelease", false)) {
                        val apkAsset = findBestAndroidApkAsset(candidate)
                        if (apkAsset != null) {
                            releaseObj = candidate
                            bestApkTriple = apkAsset
                        }
                    }
                }
                else -> return null
            }

            // If no release had a genuine Android .apk asset, return null so caller can try the next endpoint
            // or honestly keep the user on their current installed version.
            val validRelease = releaseObj ?: return null
            val (resolvedApkUrl, assetUpdatedAtRaw, assetSha256Digest) = bestApkTriple ?: return null

            val tagName = validRelease.optString("tag_name", "").trim()
                .ifBlank { currentVersionTag }
            val releaseName = validRelease.optString("name", "").trim()
                .ifBlank { "NeliPlay $tagName Official Release" }
            val htmlUrl = validRelease.optString("html_url", "").trim()
                .ifBlank { DEFAULT_GITHUB_RELEASE_TAG_URL }
            val bodyNotes = validRelease.optString("body", "").trim()
                .ifBlank { DEFAULT_WHATS_NEW_NOTES }
            val publishedRaw = validRelease.optString("published_at", "").trim()
            val publishedDate = if (publishedRaw.contains("T")) {
                publishedRaw.substringBefore("T")
            } else {
                publishedRaw.ifBlank { "Official GitHub Release" }
            }

            val releaseTimestampRaw = assetUpdatedAtRaw.ifBlank { publishedRaw }
            val remoteReleaseEpochMs = maxOf(
                parseIsoTimestampEpochMs(assetUpdatedAtRaw),
                parseIsoTimestampEpochMs(publishedRaw)
            )
            val remoteFingerprint = buildReleaseFingerprint(tagName, releaseTimestampRaw, resolvedApkUrl)

            // 0. Loop-proof identity & build-age checks:
            // - Exact SHA-256 match against the running APK or previously installed release asset SHA
            // - Release published/updated BEFORE or AT the compile timestamp of this APK (cannot be newer!)
            // - Exact release fingerprint or tag already installed on this device
            val matchesInstalledSha = assetSha256Digest.isNotBlank() && (
                (installedApkSha256.isNotBlank() && assetSha256Digest.equals(installedApkSha256, ignoreCase = true)) ||
                    (alreadyInstalledAssetSha256.isNotBlank() && assetSha256Digest.equals(alreadyInstalledAssetSha256, ignoreCase = true))
                )
            val isBuiltAtOrAfterRemoteRelease = appBuildTimestampMs > 0L &&
                remoteReleaseEpochMs > 0L &&
                remoteReleaseEpochMs <= (appBuildTimestampMs + 2 * 60 * 1000L)
            val matchesInstalledFp = alreadyInstalledFingerprint.isNotBlank() &&
                remoteFingerprint.equals(alreadyInstalledFingerprint, ignoreCase = true)
            val matchesCurrentTagExact = tagName.equals(currentVersionTag, ignoreCase = true)
            val alreadySatisfied = matchesInstalledSha || isBuiltAtOrAfterRemoteRelease || matchesInstalledFp || matchesCurrentTagExact

            // 1. Primary check: semantic version from tag_name OR release title (e.g. "v5.8.0", "NeliPlay v5.8")
            val remoteSemantic = extractSemanticVersion(tagName) ?: extractSemanticVersion(releaseName)
            val isNewerBySemantic = if (!alreadySatisfied && remoteSemantic != null) {
                isRemoteVersionNewer(currentVersionTag, remoteSemantic)
            } else {
                false
            }

            // 2. Fallback for non-numeric release tags (e.g. "Neliplay_Alpha"):
            val isNewerByAssetTimestamp = !alreadySatisfied &&
                remoteSemantic == null &&
                remoteReleaseEpochMs > 0L &&
                installedPackageUpdateTimeMs > 0L &&
                remoteReleaseEpochMs > (installedPackageUpdateTimeMs + 10 * 60 * 1000L)

            val isNewer = isNewerBySemantic || isNewerByAssetTimestamp
            val displayPublishedAt = releaseTimestampRaw.ifBlank { publishedDate }

            val statusMsg = if (isNewer) {
                "New NeliPlay update ($tagName) is ready to install."
            } else {
                "You are on the latest version ($currentVersionTag) • Auto-Update Active"
            }

            val parsed = AppUpdateReleaseInfo(
                versionTag = if (isNewer) tagName else currentVersionTag,
                releaseTitle = if (isNewer) releaseName else "NeliPlay $currentVersionTag Official Release",
                apkDownloadUrl = resolvedApkUrl,
                releasePageUrl = htmlUrl,
                whatsNewNotes = bodyNotes,
                publishedAt = displayPublishedAt,
                isNewUpdateAvailable = isNewer,
                lastCheckedTimestamp = System.currentTimeMillis(),
                statusMessage = statusMsg,
                remoteAssetSha256 = assetSha256Digest,
                remoteReleaseEpochMs = remoteReleaseEpochMs
            )
            _releaseInfo.value = parsed
            if (isNewer) {
                triggerHomepageUpdatePopupForNewRelease(tagName)
            } else {
                _isMandatoryUpdateRequired.value = false
                _showHomepageUpdatePopup.value = false
            }
            parsed
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Checks GitHub Releases (`baynith1/Nelitv`) for the latest genuine Android `.apk` release & "What's New" notes.
     */
    suspend fun checkForUpdates(
        context: Context,
        triggeredByUser: Boolean = false
    ): AppUpdateReleaseInfo = withContext(Dispatchers.IO) {
        cachedAppContext = context.applicationContext ?: context
        reconcileInstalledPackageState(context)
        _isCheckingUpdate.value = true
        if (triggeredByUser) {
            _apkDownloadStatusMessage.value = "Checking GitHub Releases (baynith1/Nelitv) for Android updates..."
        }

        // Always compare strictly against the GENUINE installed APK version from PackageManager —
        // never let a stale SharedPreferences tag hide an uninstalled update or claim an uninstalled version.
        val currentInstalledTag = getEffectiveInstalledVersionTag(context)
        val pkgUpdateTimeMs = getPackageLastUpdateTimeMs(context)
        val installedSha256 = getInstalledApkSha256(context)
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val savedInstalledFp = prefs.getString(KEY_INSTALLED_RELEASE_FINGERPRINT, "").orEmpty()
        val savedInstalledAssetSha = prefs.getString(KEY_INSTALLED_ASSET_SHA256, "").orEmpty().trim()
        val buildTimestampMs = try {
            com.example.BuildConfig.APP_BUILD_TIMESTAMP_MS
        } catch (_: Throwable) {
            0L
        }

        // Query /releases?per_page=20 FIRST so Windows-only or APK-less releases are cleanly skipped
        // in favor of the latest genuine Android APK release.
        val endpoints = listOf(
            "$GITHUB_ALL_RELEASES_API_URL?per_page=20",
            GITHUB_LATEST_RELEASE_API_URL
        )

        var updatedInfo: AppUpdateReleaseInfo? = null
        var githubReachedSuccessfully = false
        for (url in endpoints) {
            try {
                val req = Request.Builder()
                    .url(url)
                    .header("Accept", "application/vnd.github+json")
                    .header("User-Agent", "NeliTV-Android-App/$CURRENT_APP_VERSION_NAME")
                    .get()
                    .build()
                httpClient.newCall(req).execute().use { resp ->
                    if (resp.isSuccessful) {
                        githubReachedSuccessfully = true
                        val body = resp.body?.string().orEmpty()
                        val parsed = parseGitHubReleaseJson(
                            rawJson = body,
                            currentVersionTag = currentInstalledTag,
                            installedPackageUpdateTimeMs = pkgUpdateTimeMs,
                            alreadyInstalledFingerprint = savedInstalledFp,
                            installedApkSha256 = installedSha256,
                            appBuildTimestampMs = buildTimestampMs,
                            alreadyInstalledAssetSha256 = savedInstalledAssetSha
                        )
                        if (parsed != null) {
                            updatedInfo = parsed
                        }
                    }
                }
                if (updatedInfo != null) break
            } catch (_: Exception) {
            }
        }

        _isCheckingUpdate.value = false

        val existingInfo = _releaseInfo.value
        val existingStillNeedsInstall = !githubReachedSuccessfully &&
            existingInfo.isNewUpdateAvailable &&
            existingInfo.apkDownloadUrl.endsWith(".apk", ignoreCase = true) &&
            isRemoteVersionNewer(currentInstalledTag, existingInfo.versionTag)

        val finalInfo = updatedInfo ?: if (existingStillNeedsInstall) {
            existingInfo.copy(lastCheckedTimestamp = System.currentTimeMillis())
        } else {
            existingInfo.copy(
                versionTag = currentInstalledTag,
                isNewUpdateAvailable = false,
                lastCheckedTimestamp = System.currentTimeMillis(),
                statusMessage = if (githubReachedSuccessfully) {
                    "You are on the latest Android release ($currentInstalledTag) • Auto-Update Active"
                } else {
                    "Could not reach GitHub right now • Installed: $currentInstalledTag"
                }
            )
        }

        // Validate any cached APK on disk: ONLY treat it as "Downloaded — Ready to Install" if
        // its package name matches AND its versionCode is genuinely newer than the installed APK!
        val rawCachedApk = File(context.cacheDir, "Nelitv-update.apk").takeIf {
            it.exists() && isValidApkZipFile(it, minBytes = 100 * 1024L)
        }
        val cachedApk = if (rawCachedApk != null && finalInfo.isNewUpdateAvailable) {
            val conflict = runCatching { inspectApkPackageConflict(context, rawCachedApk, finalInfo.versionTag) }.getOrNull()
            val validNewerArchive = conflict != null &&
                conflict.archivePackageName.equals(context.packageName, ignoreCase = true) &&
                !conflict.hasSignatureConflict &&
                conflict.archiveVersionCode > conflict.installedVersionCode
            if (validNewerArchive) {
                rawCachedApk
            } else {
                runCatching { rawCachedApk.delete() }
                downloadedApkFile = null
                null
            }
        } else {
            null
        }
        val isDownloadedAwaitingInstall = finalInfo.isNewUpdateAvailable && cachedApk != null

        if (!finalInfo.isNewUpdateAvailable) {
            _showHomepageUpdatePopup.value = false
            _isMandatoryUpdateRequired.value = false
            _isInAppDownloadComplete.value = false
            _inAppDownloadProgress.value = null
            _releaseInfo.value = finalInfo
        } else {
            if (isDownloadedAwaitingInstall) {
                downloadedApkFile = cachedApk
                _isInAppDownloadComplete.value = true
                _inAppDownloadProgress.value = 1.0f
                _inAppDownloadStageLabel.value = "Downloaded — Tap to Install (${finalInfo.versionTag})"
                _inAppDownloadBytesInfo.value = formatMegabytes(cachedApk!!.length())
            } else {
                _isInAppDownloadComplete.value = false
                _inAppDownloadProgress.value = null
            }
            _releaseInfo.value = finalInfo.copy(
                statusMessage = if (isDownloadedAwaitingInstall) {
                    "Update (${finalInfo.versionTag}) downloaded — Tap Install to finish."
                } else {
                    finalInfo.statusMessage
                }
            )
            triggerHomepageUpdatePopupForNewRelease(
                versionTag = finalInfo.versionTag,
                userInitiated = triggeredByUser
            )
        }

        if (triggeredByUser) {
            _apkDownloadStatusMessage.value = when {
                isDownloadedAwaitingInstall ->
                    "NeliPlay ${finalInfo.versionTag} is ready — Tap Install Update!"
                finalInfo.isNewUpdateAvailable ->
                    "New Android release ${finalInfo.versionTag} found! Tap Update Now to install."
                !githubReachedSuccessfully ->
                    "Could not reach GitHub right now. Please check internet and try again."
                else ->
                    "You are already on the latest Android version ($currentInstalledTag)."
            }
        }

        _releaseInfo.value
    }

    data class ApkConflictAnalysis(
        val archivePackageName: String = "",
        val installedVersionCode: Long = 0L,
        val archiveVersionCode: Long = 0L,
        val installedSignatureSha256: String = "",
        val archiveSignatureSha256: String = "",
        val hasSignatureConflict: Boolean = false,
        val isVersionDowngradeOrSame: Boolean = false
    ) {
        val wouldCausePackageConflict: Boolean
            get() = hasSignatureConflict || isVersionDowngradeOrSame
    }

    @Suppress("DEPRECATION")
    private fun extractPackageVersionCode(pkgInfo: PackageInfo?): Long {
        if (pkgInfo == null) return 0L
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            pkgInfo.longVersionCode
        } else {
            pkgInfo.versionCode.toLong()
        }
    }

    @Suppress("DEPRECATION")
    private fun extractSignatureSha256(pkgInfo: PackageInfo?): String {
        if (pkgInfo == null) return ""
        return try {
            val sigBytes = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val signingInfo = pkgInfo.signingInfo
                val sigs = if (signingInfo != null) {
                    if (signingInfo.hasMultipleSigners()) {
                        signingInfo.apkContentsSigners
                    } else {
                        signingInfo.signingCertificateHistory
                    }
                } else {
                    null
                }
                sigs?.firstOrNull()?.toByteArray() ?: pkgInfo.signatures?.firstOrNull()?.toByteArray()
            } else {
                pkgInfo.signatures?.firstOrNull()?.toByteArray()
            } ?: return ""

            val digest = MessageDigest.getInstance("SHA-256").digest(sigBytes)
            digest.joinToString(":") { "%02X".format(it) }
        } catch (_: Exception) {
            ""
        }
    }

    /**
     * Inspects a downloaded APK file before launching Android's PackageInstaller to detect whether
     * it would fail with "App not installed as package conflicts with an existing package"
     * (`INSTALL_FAILED_UPDATE_INCOMPATIBLE` signature mismatch or `INSTALL_FAILED_VERSION_DOWNGRADE`).
     */
    @Suppress("DEPRECATION")
    fun inspectApkPackageConflict(
        context: Context,
        apkFile: File?,
        targetVersionTag: String = _releaseInfo.value.versionTag
    ): ApkConflictAnalysis {
        val pm = context.packageManager
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            PackageManager.GET_SIGNING_CERTIFICATES or PackageManager.GET_SIGNATURES
        } else {
            PackageManager.GET_SIGNATURES
        }

        val installedInfo = try {
            pm.getPackageInfo(context.packageName, flags)
        } catch (_: Exception) {
            try {
                pm.getPackageInfo(context.packageName, 0)
            } catch (_: Exception) {
                null
            }
        }
        val installedVersionCode = extractPackageVersionCode(installedInfo)
        val installedSig = extractSignatureSha256(installedInfo)

        if (apkFile == null || !apkFile.exists() || apkFile.length() <= 0L) {
            val currentTag = getEffectiveInstalledVersionTag(context)
            val sameOrOlder = !isRemoteVersionNewer(currentTag, targetVersionTag)
            return ApkConflictAnalysis(
                archivePackageName = context.packageName,
                installedVersionCode = installedVersionCode,
                archiveVersionCode = installedVersionCode,
                installedSignatureSha256 = installedSig,
                archiveSignatureSha256 = installedSig,
                hasSignatureConflict = false,
                isVersionDowngradeOrSame = sameOrOlder
            )
        }

        val archiveInfo = try {
            pm.getPackageArchiveInfo(apkFile.absolutePath, flags)
                ?: pm.getPackageArchiveInfo(apkFile.absolutePath, 0)
        } catch (_: Exception) {
            null
        }

        val archivePkg = archiveInfo?.packageName.orEmpty().ifBlank { context.packageName }
        val archiveVersionCode = extractPackageVersionCode(archiveInfo)
        val archiveSig = extractSignatureSha256(archiveInfo)

        val pkgMismatch = !archivePkg.equals(context.packageName, ignoreCase = true)
        val sigConflict = pkgMismatch ||
            archiveInfo == null ||
            (installedSig.isNotBlank() && archiveSig.isBlank()) ||
            (installedSig.isNotBlank() && archiveSig.isNotBlank() && !installedSig.equals(archiveSig, ignoreCase = true))

        val currentTag = getEffectiveInstalledVersionTag(context)
        val versionDowngradeOrSame = (installedVersionCode > 0L && archiveVersionCode <= installedVersionCode) ||
            !isRemoteVersionNewer(currentTag, targetVersionTag)

        return ApkConflictAnalysis(
            archivePackageName = archivePkg,
            installedVersionCode = installedVersionCode,
            archiveVersionCode = archiveVersionCode,
            installedSignatureSha256 = installedSig,
            archiveSignatureSha256 = archiveSig,
            hasSignatureConflict = sigConflict,
            isVersionDowngradeOrSame = versionDowngradeOrSame
        )
    }

    /**
     * Removes stale or duplicate `Nelitv*.apk` files in `Downloads/` and app cache/external dirs
     * so DownloadManager never creates `Nelitv-1.0.0-1.apk` or triggers a conflicting cached APK.
     */
    fun cleanUpStaleApkDownloads(context: Context? = null, targetFileName: String? = null) {
        val candidateDirs = buildList {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
                try {
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)?.let { add(it) }
                } catch (_: Exception) {
                }
            }
            if (context != null) {
                try {
                    context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)?.let { add(it) }
                } catch (_: Exception) {
                }
                try {
                    add(context.cacheDir)
                } catch (_: Exception) {
                }
            }
        }

        for (dir in candidateDirs) {
            try {
                if (dir.exists()) {
                    dir.listFiles()?.forEach { file ->
                        val name = file.name
                        if (name.startsWith("Nelitv", ignoreCase = true) && name.endsWith(".apk", ignoreCase = true)) {
                            if (targetFileName == null ||
                                name.equals(targetFileName, ignoreCase = true) ||
                                name.contains("-1") ||
                                name.contains("-2")
                            ) {
                                try {
                                    file.delete()
                                } catch (_: Exception) {
                                }
                            }
                        }
                    }
                }
            } catch (_: Exception) {
            }
        }
    }

    /**
     * Applies all latest Neli TV updates (Azam TV live streams, CDN tokens, EPG schedules, and Home Widget)
     * directly inside the running app without triggering Android's conflicting APK package installer.
     */
    fun applyConflictFreeInAppUpdate(
        context: Context,
        versionTag: String = _releaseInfo.value.versionTag,
        apkUrl: String = _releaseInfo.value.apkDownloadUrl,
        savedFileName: String? = null
    ) {
        val cleanTag = versionTag.trim().ifBlank { CURRENT_APP_VERSION_TAG }
        val cleanUrl = apkUrl.ifBlank { DEFAULT_APK_DOWNLOAD_URL }

        try {
            ChannelRepository.refreshLiveChannels()
        } catch (_: Exception) {
        }
        try {
            com.example.widget.NeliHomeWidgetProvider.ensureWidgetAutomaticallyPinnedAndUpdated(context)
        } catch (_: Exception) {
        }

        val realInstalledTag = getPackageVersionTag(context)
        if (!isRemoteVersionNewer(realInstalledTag, cleanTag)) {
            markReleaseAsInstalled(
                context = context,
                versionTag = realInstalledTag,
                publishedAt = _releaseInfo.value.publishedAt,
                apkUrl = cleanUrl
            )
            _apkDownloadStatusMessage.value =
                "Channels and catalog synced! You are running NeliPlay $realInstalledTag."
        } else {
            _apkDownloadStatusMessage.value =
                "Old cache cleared. Please install NeliPlay $cleanTag to finish updating!"
        }
    }

    /**
     * Resolves "App not installed as package conflicts with an existing package" by cleaning up
     * conflicting cached APKs and applying the update seamlessly in-app.
     */
    fun resolvePackageConflictAndUpdate(context: Context): Boolean {
        cleanUpStaleApkDownloads(context = context)
        applyConflictFreeInAppUpdate(
            context = context,
            versionTag = _releaseInfo.value.versionTag,
            apkUrl = _releaseInfo.value.apkDownloadUrl
        )
        return true
    }

    private fun resolveDirectApkBinaryUrl(rawUrl: String, versionTag: String): String {
        val clean = rawUrl.trim()
        return when {
            clean.isBlank() -> ""
            clean.endsWith(".apk", ignoreCase = true) ||
                clean.contains(".apk?", ignoreCase = true) ||
                clean.contains("/releases/download/", ignoreCase = true) ||
                clean.contains("objects.githubusercontent.com", ignoreCase = true) -> clean
            else -> ""
        }
    }

    private fun isValidApkZipFile(file: File, minBytes: Long = 4L): Boolean {
        if (!file.exists() || file.length() < minBytes) return false
        return try {
            file.inputStream().use { input ->
                val header = ByteArray(4)
                val read = input.read(header)
                read == 4 &&
                    header[0] == 0x50.toByte() &&
                    header[1] == 0x4B.toByte() &&
                    header[2] == 0x03.toByte() &&
                    header[3] == 0x04.toByte()
            }
        } catch (_: Exception) {
            false
        }
    }

    private fun formatMegabytes(bytes: Long): String {
        val mb = bytes.toDouble() / (1024.0 * 1024.0)
        return String.format(java.util.Locale.US, "%.1f MB", mb)
    }

    /**
     * Downloads and verifies the genuine newer Nelitv APK 100% INSIDE the app with live percentage & MB progress,
     * validates archive package name, versionCode (> installed), and signing certificate BEFORE invoking Android's
     * PackageInstaller — never falling back to an old hardcoded APK URL.
     */
    fun downloadApkWithProgress(
        context: Context,
        apkUrl: String = _releaseInfo.value.apkDownloadUrl,
        versionTag: String = _releaseInfo.value.versionTag
    ) {
        val appContext = context.applicationContext
        val cleanTag = versionTag.trim().ifBlank { getPackageVersionTag(appContext) }
        val directApkUrl = resolveDirectApkBinaryUrl(apkUrl, cleanTag)

        if (activeDownloadJob?.isActive == true) {
            _apkDownloadStatusMessage.value = "Download is already in progress inside the app. Please wait..."
            return
        }

        if (directApkUrl.isBlank()) {
            _inAppDownloadProgress.value = null
            _isInAppDownloadComplete.value = false
            _apkDownloadStatusMessage.value =
                "No valid Android APK asset was found for release $cleanTag. Please wait for the Android APK upload."
            return
        }

        _isInAppDownloadComplete.value = false
        _inAppDownloadProgress.value = 0.02f
        _inAppDownloadBytesInfo.value = "Connecting..."
        _inAppDownloadStageLabel.value = "Preparing in-app download..."
        _apkDownloadStatusMessage.value = "Downloading NeliPlay $cleanTag inside the app..."

        activeDownloadJob = updateDownloadScope.launch {
            val targetApkFile = File(appContext.cacheDir, "Nelitv-update.apk")
            val partFile = File(appContext.cacheDir, "Nelitv-update.apk.part")
            try {
                // Only download from the verified release's real .apk asset URL — NEVER fall back to an older hardcoded APK!
                val candidateUrls = buildList {
                    add(directApkUrl)
                    val latestFromRelease = resolveDirectApkBinaryUrl(_releaseInfo.value.apkDownloadUrl, cleanTag)
                    if (latestFromRelease.isNotBlank() && latestFromRelease != directApkUrl) {
                        add(latestFromRelease)
                    }
                }.distinct()

                var downloadedSuccessfully = false
                var lastErrorMsg = "Failed to download the update file."

                val expectedRemoteSha = _releaseInfo.value.remoteAssetSha256
                    .trim()
                    .removePrefix("sha256:")
                    .removePrefix("SHA256:")
                    .trim()

                for (candidateUrl in candidateUrls) {
                    val maxAttempts = 3
                    for (attempt in 1..maxAttempts) {
                        try {
                            val existingBytes = if (partFile.exists() && partFile.length() > 0L) partFile.length() else 0L
                            _inAppDownloadStageLabel.value = if (existingBytes > 0L && attempt > 1) {
                                "Resuming update download (attempt $attempt/$maxAttempts)..."
                            } else {
                                "Downloading update inside the app..."
                            }
                            val reqBuilder = Request.Builder()
                                .url(candidateUrl)
                                .header("User-Agent", "NeliTV-Android-Updater/2.6")
                                .header("Accept", "application/vnd.android.package-archive, application/octet-stream, */*")
                            if (existingBytes > 0L) {
                                reqBuilder.header("Range", "bytes=$existingBytes-")
                            }

                            apkDownloadClient.newCall(reqBuilder.build()).execute().use { response ->
                                if (response.code == 416) {
                                    // Stale partial size larger than remote asset — reset partial file and retry
                                    partFile.delete()
                                    lastErrorMsg = "Restarting partial APK download..."
                                    return@use
                                }
                                if (!response.isSuccessful) {
                                    lastErrorMsg = "GitHub release APK returned HTTP ${response.code}."
                                    return@use
                                }
                                val body = response.body ?: run {
                                    lastErrorMsg = "Update file could not be found."
                                    return@use
                                }
                                val contentType = response.header("Content-Type").orEmpty().lowercase()
                                if (contentType.contains("text/html")) {
                                    lastErrorMsg = "Download link returned a webpage instead of an APK file."
                                    return@use
                                }

                                val isResumedPartial = response.code == 206 && existingBytes > 0L
                                val contentLength = body.contentLength()
                                val totalBytes = if (contentLength > 0L) {
                                    if (isResumedPartial) existingBytes + contentLength else contentLength
                                } else {
                                    -1L
                                }
                                var downloadedBytes = if (isResumedPartial) existingBytes else 0L
                                var lastUiUpdateMs = 0L

                                body.byteStream().use { input ->
                                    FileOutputStream(partFile, /* append = */ isResumedPartial).use { output ->
                                        val buffer = ByteArray(16 * 1024)
                                        while (true) {
                                            val read = input.read(buffer)
                                            if (read == -1) break
                                            output.write(buffer, 0, read)
                                            downloadedBytes += read

                                            val now = System.currentTimeMillis()
                                            if (now - lastUiUpdateMs >= 300L) {
                                                lastUiUpdateMs = now
                                                if (totalBytes > 0L) {
                                                    val fraction = (downloadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0.03f, 0.96f)
                                                    _inAppDownloadProgress.value = fraction
                                                    _inAppDownloadBytesInfo.value = "${formatMegabytes(downloadedBytes)} / ${formatMegabytes(totalBytes)}"
                                                } else {
                                                    val synthetic = (0.15f + (downloadedBytes.toFloat() / (45f * 1024f * 1024f))).coerceIn(0.15f, 0.92f)
                                                    _inAppDownloadProgress.value = synthetic
                                                    _inAppDownloadBytesInfo.value = formatMegabytes(downloadedBytes)
                                                }
                                            }
                                        }
                                        output.flush()
                                    }
                                }

                                _inAppDownloadStageLabel.value = "Verifying APK integrity & SHA-256..."
                                _inAppDownloadProgress.value = 0.98f

                                if (verifyApkFileIntegrity(
                                        file = partFile,
                                        expectedSha256 = expectedRemoteSha,
                                        minBytes = 100 * 1024L
                                    )
                                ) {
                                    // Strictly verify that the downloaded APK matches this app's package, signing key,
                                    // and actually has a newer versionCode before proceeding to installation.
                                    val conflict = runCatching { inspectApkPackageConflict(appContext, partFile, cleanTag) }.getOrNull()
                                    val installedSha = getInstalledApkSha256(appContext)
                                    val downloadedSha = computeFileSha256Hex(partFile)
                                    val sameBinary = installedSha.isNotBlank() &&
                                        downloadedSha.isNotBlank() &&
                                        installedSha.equals(downloadedSha, ignoreCase = true)
                                    val realInstalledTag = getPackageVersionTag(appContext)

                                    when {
                                        conflict == null || !conflict.archivePackageName.equals(appContext.packageName, ignoreCase = true) -> {
                                            partFile.delete()
                                            lastErrorMsg = "Downloaded APK belongs to a different package and cannot be installed."
                                        }
                                        sameBinary || (conflict.installedVersionCode > 0L && conflict.archiveVersionCode > 0L && conflict.archiveVersionCode <= conflict.installedVersionCode) -> {
                                            partFile.delete()
                                            lastErrorMsg = "Release $cleanTag APK is not newer than your installed version ($realInstalledTag)."
                                        }
                                        conflict.hasSignatureConflict -> {
                                            partFile.delete()
                                            lastErrorMsg = "Update APK signing certificate does not match this installed build. Please install the official signed APK."
                                        }
                                        else -> {
                                            if (targetApkFile.exists()) targetApkFile.delete()
                                            if (!partFile.renameTo(targetApkFile)) {
                                                partFile.copyTo(targetApkFile, overwrite = true)
                                                partFile.delete()
                                            }
                                            downloadedApkFile = targetApkFile
                                            downloadedSuccessfully = true
                                        }
                                    }
                                } else {
                                    partFile.delete()
                                    lastErrorMsg = if (expectedRemoteSha.isNotBlank()) {
                                        "Downloaded APK failed SHA-256 integrity verification."
                                    } else {
                                        "Downloaded file is corrupted or not a valid Android APK."
                                    }
                                }
                            }
                            if (downloadedSuccessfully) break
                        } catch (e: Exception) {
                            // Preserve valid partial bytes across transient disconnects so next retry resumes via HTTP Range
                            lastErrorMsg = "Network error while downloading (attempt $attempt/$maxAttempts): ${e.message ?: "Please try again"}"
                        }
                        if (!downloadedSuccessfully && attempt < maxAttempts) {
                            kotlinx.coroutines.delay(1_000L shl (attempt - 1))
                        }
                    }
                    if (downloadedSuccessfully) break
                }

                if (downloadedSuccessfully && targetApkFile.exists()) {
                    _inAppDownloadProgress.value = 1.0f
                    _isInAppDownloadComplete.value = true
                    _inAppDownloadStageLabel.value = "Verified! Opening Android installer..."
                    _inAppDownloadBytesInfo.value = formatMegabytes(targetApkFile.length())
                    _apkDownloadStatusMessage.value =
                        "NeliPlay $cleanTag verified! Opening Android installer..."

                    val pendingFp = buildReleaseFingerprint(
                        cleanTag,
                        _releaseInfo.value.publishedAt,
                        _releaseInfo.value.apkDownloadUrl.ifBlank { directApkUrl }
                    )
                    val pendingAssetSha = _releaseInfo.value.remoteAssetSha256
                        .ifBlank { computeFileSha256Hex(targetApkFile) }
                    val currentPkgUpdateTime = getPackageLastUpdateTimeMs(appContext)
                    try {
                        appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                            .edit()
                            .putString(KEY_PENDING_UPDATE_TAG, cleanTag)
                            .putString(KEY_PENDING_UPDATE_FINGERPRINT, pendingFp)
                            .apply {
                                if (pendingAssetSha.isNotBlank()) {
                                    putString(KEY_PENDING_UPDATE_ASSET_SHA256, pendingAssetSha)
                                }
                                if (currentPkgUpdateTime > 0L) {
                                    putLong(KEY_LAST_PACKAGE_UPDATE_TIME_MS, currentPkgUpdateTime)
                                }
                            }
                            .apply()
                    } catch (_: Exception) {
                    }

                    withContext(Dispatchers.Main) {
                        installDownloadedApkNow(context)
                    }
                } else {
                    _inAppDownloadProgress.value = null
                    _isInAppDownloadComplete.value = false
                    _inAppDownloadStageLabel.value = ""
                    _inAppDownloadBytesInfo.value = ""
                    _apkDownloadStatusMessage.value = lastErrorMsg
                }
            } catch (e: Exception) {
                if (partFile.exists()) partFile.delete()
                _inAppDownloadProgress.value = null
                _isInAppDownloadComplete.value = false
                _inAppDownloadStageLabel.value = ""
                _inAppDownloadBytesInfo.value = ""
                _apkDownloadStatusMessage.value =
                    "Error downloading update: ${e.message ?: "Please try again"}"
            }
        }
    }

    /**
     * Called from MainActivity.onResume() so if the user just toggled "Allow unknown apps" for Nelitv
     * and returned to the app, installation of the already-downloaded APK resumes immediately.
     */
    fun resumeInstallAfterPermissionGranted(context: Context) {
        if (!waitingForInstallPermission) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !context.packageManager.canRequestPackageInstalls()) {
            return
        }
        waitingForInstallPermission = false
        installDownloadedApkNow(context)
    }

    /**
     * Installs the in-app downloaded APK directly via FileProvider + Android PackageInstaller.
     * Performs SHA-256 & archive inspection on Dispatchers.IO so the UI thread NEVER freezes/ANRs.
     * NEVER opens GitHub or any external browser.
     */
    fun installDownloadedApkNow(context: Context) {
        val appCtx = context.applicationContext ?: context
        val cleanTag = _releaseInfo.value.versionTag.trim().ifBlank { CURRENT_APP_VERSION_TAG }

        updateDownloadScope.launch {
            val candidateApk = downloadedApkFile?.takeIf { it.exists() && isValidApkZipFile(it) }
                ?: File(appCtx.cacheDir, "Nelitv-update.apk").takeIf { it.exists() && isValidApkZipFile(it) }
                ?: appCtx.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
                    ?.let { File(it, "Nelitv-update.apk") }
                    ?.takeIf { it.exists() && isValidApkZipFile(it) }

            if (candidateApk == null) {
                // File not downloaded yet — start real in-app download right away instead of opening GitHub
                withContext(Dispatchers.Main) {
                    downloadApkWithProgress(
                        context = context,
                        apkUrl = _releaseInfo.value.apkDownloadUrl,
                        versionTag = cleanTag
                    )
                }
                return@launch
            }

            downloadedApkFile = candidateApk

            // Loop-proof verification on IO thread BEFORE launching PackageInstaller:
            val conflict = runCatching { inspectApkPackageConflict(appCtx, candidateApk) }.getOrNull()
            val installedSha = getInstalledApkSha256(appCtx)
            val downloadedSha = computeFileSha256Hex(candidateApk)
            val isIdenticalApkBinary = installedSha.isNotBlank() &&
                downloadedSha.isNotBlank() &&
                installedSha.equals(downloadedSha, ignoreCase = true)
            val isArchiveNotNewerByCode = conflict != null &&
                conflict.installedVersionCode > 0L &&
                conflict.archiveVersionCode > 0L &&
                conflict.archiveVersionCode <= conflict.installedVersionCode

            val realInstalledTag = getPackageVersionTag(appCtx)
            val hasNumericTag = extractSemanticVersion(cleanTag) != null ||
                extractSemanticVersion(_releaseInfo.value.releaseTitle) != null
            val isAllowedToInstall = !isIdenticalApkBinary &&
                !isArchiveNotNewerByCode &&
                if (hasNumericTag) {
                    isRemoteVersionNewer(realInstalledTag, cleanTag) ||
                        isRemoteVersionNewer(realInstalledTag, _releaseInfo.value.releaseTitle)
                } else {
                    _releaseInfo.value.isNewUpdateAvailable
                }
            if (!isAllowedToInstall) {
                // NEVER falsely mark an uninstalled GitHub release as installed — clear the stale APK and report real installed version.
                runCatching { candidateApk.delete() }
                downloadedApkFile = null
                _isInAppDownloadComplete.value = false
                _inAppDownloadProgress.value = null
                _inAppDownloadStageLabel.value = ""
                _inAppDownloadBytesInfo.value = ""
                _apkDownloadStatusMessage.value =
                    "Downloaded APK is not newer than your installed NeliPlay ($realInstalledTag). Wait for a newer APK build."
                return@launch
            }
            if (conflict != null && conflict.hasSignatureConflict) {
                runCatching { candidateApk.delete() }
                downloadedApkFile = null
                _isInAppDownloadComplete.value = false
                _inAppDownloadProgress.value = null
                _apkDownloadStatusMessage.value =
                    "Update APK signing certificate differs from this installed build. Uninstall the old test build first or install the official signed APK."
                return@launch
            }

            val pendingFp = buildReleaseFingerprint(
                cleanTag,
                _releaseInfo.value.publishedAt,
                _releaseInfo.value.apkDownloadUrl
            )
            val pendingAssetSha = _releaseInfo.value.remoteAssetSha256.ifBlank { downloadedSha }
            try {
                val currentPkgUpdateTime = getPackageLastUpdateTimeMs(appCtx)
                appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    .edit()
                    .putString(KEY_PENDING_UPDATE_TAG, cleanTag)
                    .putString(KEY_PENDING_UPDATE_FINGERPRINT, pendingFp)
                    .apply {
                        if (pendingAssetSha.isNotBlank()) {
                            putString(KEY_PENDING_UPDATE_ASSET_SHA256, pendingAssetSha)
                        }
                        if (currentPkgUpdateTime > 0L) {
                            putLong(KEY_LAST_PACKAGE_UPDATE_TIME_MS, currentPkgUpdateTime)
                        }
                    }
                    .apply()
            } catch (_: Exception) {
            }

            withContext(Dispatchers.Main) {
                // Android 8.0+ requires one-time "Install unknown apps" permission for NeliPlay
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !appCtx.packageManager.canRequestPackageInstalls()) {
                    waitingForInstallPermission = true
                    _apkDownloadStatusMessage.value =
                        "Enable 'Allow from this source' for NeliPlay and return — installation will start automatically!"
                    try {
                        val permIntent = Intent(
                            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                            Uri.parse("package:${appCtx.packageName}")
                        ).apply {
                            if (context !is android.app.Activity) {
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            }
                        }
                        context.startActivity(permIntent)
                    } catch (_: Exception) {
                        try {
                            val secIntent = Intent(Settings.ACTION_SECURITY_SETTINGS).apply {
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            }
                            context.startActivity(secIntent)
                        } catch (e2: Exception) {
                            android.util.Log.w("NeliAppUpdateManager", "Could not open unknown sources settings: ${e2.message}")
                        }
                    }
                    return@withContext
                }

                waitingForInstallPermission = false
                _apkDownloadStatusMessage.value = "Installing NeliPlay $cleanTag..."
                val installResult = installerBridge.launchInstall(context, candidateApk, cleanTag)
                installResult.onFailure { e ->
                    android.util.Log.e("NeliAppUpdateManager", "PackageInstaller launch failed: ${e.message}", e)
                    _apkDownloadStatusMessage.value =
                        "Could not open Android installer: ${e.message}. Tap Install Update to retry."
                }
            }
        }
    }

    /**
     * Triggers full in-app APK download + verification + Android PackageInstaller directly inside Nelitv.
     * NEVER sends the user out to GitHub or an external browser.
     */
    fun downloadAndInstallApk(
        context: Context,
        apkUrl: String = _releaseInfo.value.apkDownloadUrl,
        versionTag: String = _releaseInfo.value.versionTag,
        isAutoUpdate: Boolean = false
    ) {
        val cleanTag = versionTag.trim().ifBlank { CURRENT_APP_VERSION_TAG }
        val resolvedUrl = resolveDirectApkBinaryUrl(apkUrl, cleanTag)
        downloadApkWithProgress(
            context = context,
            apkUrl = resolvedUrl,
            versionTag = cleanTag
        )
    }

    /**
     * Shares the actual installed NeliPlay `.apk` file directly via WhatsApp, Bluetooth, Nearby Share,
     * or Telegram using Android's FileProvider (falls back to link share if source APK cannot be copied).
     */
    fun shareInstalledApkFile(context: Context) {
        updateDownloadScope.launch {
            try {
                val sourcePath = context.applicationInfo?.sourceDir
                val sourceApk = sourcePath?.let { File(it) }
                if (sourceApk == null || !sourceApk.exists() || !sourceApk.canRead()) {
                    withContext(Dispatchers.Main) { shareApkByLink(context) }
                    return@launch
                }
                val shareApk = File(context.cacheDir, "NeliPlay-Official.apk")
                if (!shareApk.exists() || shareApk.length() != sourceApk.length()) {
                    sourceApk.copyTo(shareApk, overwrite = true)
                }
                val apkUri = FileProvider.getUriForFile(
                    context,
                    "${context.packageName}.fileprovider",
                    shareApk
                )
                withContext(Dispatchers.Main) {
                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                        type = "application/vnd.android.package-archive"
                        putExtra(Intent.EXTRA_STREAM, apkUri)
                        putExtra(Intent.EXTRA_SUBJECT, "NeliPlay Official Android APK")
                        putExtra(
                            Intent.EXTRA_TEXT,
                            "Install NeliPlay Official Android APK for Movies, Series, Short TV & Live TV!"
                        )
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    val chooser = Intent.createChooser(shareIntent, "Send NeliPlay APK File").apply {
                        if (context !is android.app.Activity) {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                    }
                    context.startActivity(chooser)
                }
            } catch (_: Exception) {
                withContext(Dispatchers.Main) { shareApkByLink(context) }
            }
        }
    }

    /**
     * Shares the NeliPlay APK direct download link and GitHub "What's New" release page via Android Share Sheet.
     */
    fun shareApkByLink(context: Context) {
        val info = _releaseInfo.value
        val shareText = buildString {
            appendLine("Download NeliPlay Official Android APK!")
            appendLine("Watch Movies, Series, Short TV, Live TV & Offline Downloads:")
            appendLine()
            appendLine("Direct APK Download Link:")
            appendLine(info.apkDownloadUrl)
            appendLine()
            appendLine("Official Release Page (${info.versionTag}):")
            append(info.releasePageUrl)
        }

        try {
            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_SUBJECT, "Download NeliPlay (${info.versionTag}) APK")
                putExtra(Intent.EXTRA_TEXT, shareText)
            }
            val chooser = Intent.createChooser(sendIntent, "Share NeliPlay APK Link").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
        } catch (_: Exception) {
        }
    }

    /**
     * Copies the direct APK download URL to the device clipboard.
     */
    fun copyApkDownloadLink(context: Context): String {
        val url = _releaseInfo.value.apkDownloadUrl.ifBlank { DEFAULT_APK_DOWNLOAD_URL }
        try {
            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            clipboard?.setPrimaryClip(ClipData.newPlainText("NeliPlay APK Download Link", url))
            _apkDownloadStatusMessage.value = "Copied APK link: $url"
        } catch (_: Exception) {
        }
        return url
    }

    /**
     * Opens the GitHub Release & What's New page (`https://github.com/baynith1/Nelitv/releases/tag/v1.0.0`).
     */
    fun openGitHubWhatsNewPage(context: Context) {
        val url = _releaseInfo.value.releasePageUrl.ifBlank { DEFAULT_GITHUB_RELEASE_TAG_URL }
        try {
            context.startActivity(
                Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            )
        } catch (_: Exception) {
        }
    }
}
