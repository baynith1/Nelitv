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
        val launchContext: Context = when (context) {
            is android.app.Activity -> context
            else -> appCtx
        }
        val installIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(apkUri, "application/vnd.android.package-archive")
            clipData = ClipData.newRawUri("NeliPlay Update APK", apkUri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)
            putExtra(Intent.EXTRA_NOT_UNKNOWN_SOURCE, true)
            if (launchContext !is android.app.Activity) {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
        @Suppress("DEPRECATION")
        val resolvedHandlers = runCatching {
            appCtx.packageManager.queryIntentActivities(installIntent, PackageManager.MATCH_DEFAULT_ONLY)
        }.getOrDefault(emptyList())
        val installerPackages = buildSet {
            resolvedHandlers.forEach { add(it.activityInfo.packageName) }
            add("com.google.android.packageinstaller")
            add("com.android.packageinstaller")
            add("com.samsung.android.packageinstaller")
            add("com.miui.packageinstaller")
        }
        installerPackages.forEach { pkg ->
            runCatching {
                appCtx.grantUriPermission(
                    pkg,
                    apkUri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
        }
        try {
            launchContext.startActivity(installIntent)
        } catch (_: Exception) {
            @Suppress("DEPRECATION")
            val fallbackInstall = Intent(Intent.ACTION_INSTALL_PACKAGE).apply {
                setDataAndType(apkUri, "application/vnd.android.package-archive")
                clipData = ClipData.newRawUri("NeliPlay Update APK", apkUri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)
                putExtra(Intent.EXTRA_NOT_UNKNOWN_SOURCE, true)
                putExtra(Intent.EXTRA_RETURN_RESULT, false)
                if (launchContext !is android.app.Activity) {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            }
            launchContext.startActivity(fallbackInstall)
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
        com.example.BuildConfig.VERSION_NAME.trim().ifBlank { "6.4.0" }
    } catch (_: Throwable) {
        "6.4.0"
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
        640L
    }

    @Volatile
    var installerBridge: NeliApkInstallerBridge = StandardAndroidApkInstallerBridge()

    const val DEFAULT_APK_DOWNLOAD_URL =
        "https://github.com/baynith1/Nelitv/releases/download/v6.4.0/Nelitv-release-fresh.apk"

    const val DEFAULT_GITHUB_RELEASE_TAG_URL =
        "https://github.com/baynith1/Nelitv/releases/tag/v6.4.0"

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
    private const val KEY_INSTALLED_VERSION_CODE = "installed_version_code"
    private const val KEY_INSTALLED_RELEASE_FINGERPRINT = "installed_release_fingerprint"
    private const val KEY_INSTALLED_ASSET_SHA256 = "installed_asset_sha256"
    private const val KEY_PENDING_UPDATE_TAG = "pending_update_tag"
    private const val KEY_PENDING_UPDATE_FINGERPRINT = "pending_update_fingerprint"
    private const val KEY_PENDING_UPDATE_ASSET_SHA256 = "pending_update_asset_sha256"
    private const val KEY_PENDING_UPDATE_APK_URL = "pending_update_apk_url"
    private const val KEY_PENDING_UPDATE_NOTES = "pending_update_notes"
    private const val KEY_PENDING_AUTO_INSTALL_ON_RETURN = "pending_auto_install_on_return"
    private const val KEY_LAST_PACKAGE_UPDATE_TIME_MS = "last_package_update_time_ms"
    private const val KEY_CACHED_INSTALLED_APK_SHA256 = "cached_installed_apk_sha256"
    private const val KEY_CACHED_INSTALLED_APK_UPDATE_TIME_MS = "cached_installed_apk_update_time_ms"
    const val APK_STREAM_BUFFER_SIZE_BYTES = 128 * 1024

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
            .connectionPool(okhttp3.ConnectionPool(4, 2, TimeUnit.MINUTES))
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(45, TimeUnit.SECONDS)
            .writeTimeout(45, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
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

    @Volatile
    private var cachedVerifiedApkConflictEntry: Pair<String, ApkConflictAnalysis>? = null

    @Volatile
    var isAppInForeground: Boolean = false
        private set

    @Volatile
    private var activeActivityRef: java.lang.ref.WeakReference<android.app.Activity>? = null

    @Volatile
    private var lastInstallerLaunchRealtimeMs: Long = 0L

    @Volatile
    private var pendingAutoInstallOnReturn: Boolean = false

    fun isMandatoryUpdateBlocking(): Boolean {
        return _releaseInfo.value.isNewUpdateAvailable &&
            _isMandatoryUpdateRequired.value &&
            !isRunningOnSimulatorOrEmulator()
    }

    fun getPackageVersionCode(context: Context): Long {
        return try {
            val pkgInfo = context.packageManager.getPackageInfo(context.packageName, 0)
            extractPackageVersionCode(pkgInfo)
        } catch (_: Exception) {
            CURRENT_APP_VERSION_CODE
        }
    }

    /**
     * Automatically deletes all downloaded update APK files and partial `.apk.part` files
     * after a new update has been installed (or when already up-to-date) to save phone/TV storage.
     * Returns the total number of bytes freed.
     */
    fun cleanupAllDownloadedUpdateApks(context: Context? = cachedAppContext): Long {
        val ctx = context?.applicationContext ?: context ?: return 0L
        var freedBytes = 0L

        fun deleteFileSafely(file: File?) {
            if (file == null || !file.exists() || !file.isFile) return
            val len = runCatching { file.length() }.getOrDefault(0L)
            val deleted = runCatching { file.delete() }.getOrDefault(false)
            if (deleted) {
                freedBytes += len.coerceAtLeast(0L)
            }
        }

        val candidateDirs = buildList {
            runCatching { add(ctx.cacheDir) }
            runCatching { add(File(ctx.cacheDir, "neli_updates")) }
            runCatching { ctx.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)?.let { add(it) } }
            runCatching { ctx.getExternalFilesDir(null)?.let { add(it) } }
        }

        val nowMs = System.currentTimeMillis()
        for (dir in candidateDirs) {
            runCatching {
                if (!dir.exists() || !dir.isDirectory) return@runCatching
                dir.listFiles()?.forEach { file ->
                    if (!file.isFile) return@forEach
                    val lower = file.name.lowercase(java.util.Locale.US)
                    val isUpdateApk =
                        lower == "nelitv-update.apk" ||
                            lower == "nelitv-update.apk.part" ||
                            (lower.startsWith("nelitv") && (lower.endsWith(".apk") || lower.endsWith(".apk.part"))) ||
                            (lower.startsWith("neliplay-update") && (lower.endsWith(".apk") || lower.endsWith(".apk.part"))) ||
                            (dir.name == "neli_updates" && (lower.endsWith(".apk") || lower.endsWith(".apk.part")))
                    val isStaleShareCopy =
                        lower == "neliplay-official.apk" && (nowMs - file.lastModified() > 60 * 60 * 1000L)
                    if (isUpdateApk || isStaleShareCopy) {
                        deleteFileSafely(file)
                    }
                }
            }
        }

        if (downloadedApkFile?.exists() != true) {
            downloadedApkFile = null
        }
        return freedBytes
    }

    /**
     * Called immediately on `ACTION_MY_PACKAGE_REPLACED` OR when `reconcileInstalledPackageState`
     * detects that Android installed a newer package.
     * Promotes the installed release metadata to guarantee ZERO update loop, automatically deletes
     * all downloaded update APKs to free storage, and clears all update blockers/notifications.
     */
    fun onPackageReplacedPostInstall(context: Context): Long {
        val appCtx = context.applicationContext ?: context
        cachedAppContext = appCtx
        val prefs = runCatching {
            appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        }.getOrNull()

        val realInstalledTag = getPackageVersionTag(appCtx)
        val currentPkgVersionCode = getPackageVersionCode(appCtx)
        val currentPkgUpdateTime = getPackageLastUpdateTimeMs(appCtx)
        val pendingTag = prefs?.getString(KEY_PENDING_UPDATE_TAG, "").orEmpty().trim()
        val pendingFp = prefs?.getString(KEY_PENDING_UPDATE_FINGERPRINT, "").orEmpty().trim()
        val pendingAssetSha = prefs?.getString(KEY_PENDING_UPDATE_ASSET_SHA256, "").orEmpty().trim()

        val completedTag = when {
            realInstalledTag.isNotBlank() && pendingTag.isNotBlank() && isRemoteVersionNewer(pendingTag, realInstalledTag) ->
                realInstalledTag
            pendingTag.isNotBlank() -> pendingTag
            else -> realInstalledTag
        }

        effectiveInstalledVersionTag = realInstalledTag
        if (pendingFp.isNotBlank()) {
            installedReleaseFingerprint = pendingFp
        }

        runCatching {
            prefs?.edit()
                ?.putString(KEY_INSTALLED_VERSION_TAG, completedTag)
                ?.putString(KEY_LAST_AUTO_DOWNLOADED_TAG, completedTag)
                ?.putLong(KEY_INSTALLED_VERSION_CODE, currentPkgVersionCode)
                ?.apply {
                    if (pendingFp.isNotBlank()) {
                        putString(KEY_INSTALLED_RELEASE_FINGERPRINT, pendingFp)
                    }
                    if (pendingAssetSha.isNotBlank()) {
                        putString(KEY_INSTALLED_ASSET_SHA256, pendingAssetSha)
                    }
                    if (currentPkgUpdateTime > 0L) {
                        putLong(KEY_LAST_PACKAGE_UPDATE_TIME_MS, currentPkgUpdateTime)
                    }
                }
                ?.remove(KEY_PENDING_UPDATE_TAG)
                ?.remove(KEY_PENDING_UPDATE_FINGERPRINT)
                ?.remove(KEY_PENDING_UPDATE_ASSET_SHA256)
                ?.remove(KEY_PENDING_UPDATE_APK_URL)
                ?.remove(KEY_PENDING_UPDATE_NOTES)
                ?.putBoolean(KEY_PENDING_AUTO_INSTALL_ON_RETURN, false)
                ?.apply()
        }

        pendingAutoInstallOnReturn = false
        waitingForInstallPermission = false
        lastInstallerLaunchRealtimeMs = 0L
        val freedBytes = cleanupAllDownloadedUpdateApks(appCtx)
        downloadedApkFile = null
        NeliAppUpdateDownloadService.stopDownloading(appCtx)
        NeliAppUpdateDownloadService.cancelAllUpdateNotifications(appCtx)

        dismissedPopupTagInSession = completedTag
        _isMandatoryUpdateRequired.value = false
        _isUserTriggeredPopup.value = false
        _showHomepageUpdatePopup.value = false
        _isInAppDownloadComplete.value = false
        _inAppDownloadProgress.value = null
        _inAppDownloadStageLabel.value = ""
        _inAppDownloadBytesInfo.value = ""
        _apkDownloadStatusMessage.value = null
        _releaseInfo.value = _releaseInfo.value.copy(
            versionTag = completedTag.ifBlank { realInstalledTag },
            isNewUpdateAvailable = false,
            statusMessage = "You are on the latest version (${completedTag.ifBlank { realInstalledTag }}) • Auto-Update Active"
        )
        return freedBytes
    }

    /**
     * Tracks foreground exit so if an APK download completes while the user is outside NeliPlay —
     * or if a downloaded update APK is still waiting to be installed — NeliPlay will prompt the
     * user immediately on completion and on re-entry without ever allowing access until installed.
     */
    fun onActivityPaused(activity: android.app.Activity) {
        if (activeActivityRef?.get() === activity) {
            isAppInForeground = false
        }
        val appCtx = activity.applicationContext ?: activity
        val hasPendingDownloadedApk = _releaseInfo.value.isNewUpdateAvailable &&
            (_isInAppDownloadComplete.value || findReadyDownloadedApk(appCtx) != null)
        if (hasPendingDownloadedApk) {
            // If user left the app (not just opening the system installer right this second),
            // mark auto-install prompt so returning to NeliPlay immediately opens Sanikisha/Install.
            val elapsedSinceInstallerLaunch = android.os.SystemClock.elapsedRealtime() - lastInstallerLaunchRealtimeMs
            if (lastInstallerLaunchRealtimeMs <= 0L || elapsedSinceInstallerLaunch > 2_500L) {
                pendingAutoInstallOnReturn = true
                runCatching {
                    appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                        .edit()
                        .putBoolean(KEY_PENDING_AUTO_INSTALL_ON_RETURN, true)
                        .apply()
                }
            }
        }
    }

    /**
     * Called on every `MainActivity.onResume()` (unthrottled).
     * - If the user just granted "Install unknown apps", immediately resumes PackageInstaller.
     * - Reconciles installed package state on IO thread so completed installs clear loops & delete APKs.
     * - If the user cancelled Android's installer, keeps the mandatory update screen locked over the app
     *   (NEVER allowing app usage) with the downloaded APK ready for instant 1-tap Sanikisha/Install.
     * - If a background download finished while outside the app (or user left and re-entered),
     *   automatically launches Android's installer so the user only taps "Sanikisha / Install".
     */
    fun onActivityResumed(activity: android.app.Activity, launchInstallImmediately: Boolean = false) {
        val appCtx = activity.applicationContext ?: activity
        cachedAppContext = appCtx
        activeActivityRef = java.lang.ref.WeakReference(activity)
        isAppInForeground = true

        if (waitingForInstallPermission) {
            resumeInstallAfterPermissionGranted(activity)
            if (!waitingForInstallPermission) return
        }

        updateDownloadScope.launch {
            runCatching { reconcileInstalledPackageState(appCtx) }
            val info = _releaseInfo.value
            val stillNeedsUpdate = info.isNewUpdateAvailable && isUpdateRequiredForRelease(appCtx, info)
            if (!stillNeedsUpdate) {
                _isMandatoryUpdateRequired.value = false
                _isUserTriggeredPopup.value = false
                _showHomepageUpdatePopup.value = false
                cleanupAllDownloadedUpdateApks(appCtx)
                NeliAppUpdateDownloadService.cancelAllUpdateNotifications(appCtx)
                val staleOrUnchecked = info.lastCheckedTimestamp <= 0L ||
                    (System.currentTimeMillis() - info.lastCheckedTimestamp) > 10 * 60 * 1000L
                if (staleOrUnchecked && !_isCheckingUpdate.value) {
                    runCatching { checkForUpdates(appCtx, triggeredByUser = false) }
                }
                return@launch
            }

            // Mandatory update is required on ALL devices — keep app completely locked!
            val enforceBlock = !isRunningOnSimulatorOrEmulator()
            _isMandatoryUpdateRequired.value = enforceBlock
            _showHomepageUpdatePopup.value = enforceBlock || _isUserTriggeredPopup.value

            val readyApk = findReadyDownloadedApk(appCtx)
            if (readyApk != null && activeDownloadJob?.isActive != true) {
                downloadedApkFile = readyApk
                _isInAppDownloadComplete.value = true
                _inAppDownloadProgress.value = 1.0f
                _inAppDownloadBytesInfo.value = formatMegabytes(readyApk.length())

                val prefs = runCatching {
                    appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                }.getOrNull()
                val savedAutoInstall = pendingAutoInstallOnReturn ||
                    (prefs?.getBoolean(KEY_PENDING_AUTO_INSTALL_ON_RETURN, false) == true)
                val elapsedSinceInstaller = if (lastInstallerLaunchRealtimeMs > 0L) {
                    android.os.SystemClock.elapsedRealtime() - lastInstallerLaunchRealtimeMs
                } else {
                    Long.MAX_VALUE
                }
                val justCancelledInstaller = lastInstallerLaunchRealtimeMs > 0L && elapsedSinceInstaller < 4_000L

                if ((launchInstallImmediately || savedAutoInstall) && !justCancelledInstaller) {
                    pendingAutoInstallOnReturn = false
                    runCatching {
                        prefs?.edit()?.putBoolean(KEY_PENDING_AUTO_INSTALL_ON_RETURN, false)?.apply()
                    }
                    NeliAppUpdateDownloadService.cancelReadyNotification(appCtx)
                    _inAppDownloadStageLabel.value = "Update ready — Opening Android installer..."
                    withContext(Dispatchers.Main) {
                        val hostActivity = activeActivityRef?.get()?.takeIf { !it.isFinishing && !it.isDestroyed }
                        installDownloadedApkNow(hostActivity ?: appCtx)
                    }
                } else if (justCancelledInstaller) {
                    _inAppDownloadStageLabel.value = "Update downloaded — Tap Install (Sanikisha) to continue"
                    _apkDownloadStatusMessage.value =
                        "Installation was cancelled. Tap 'Install Update (Sanikisha)' to update and open NeliPlay."
                }
            }
        }
    }

    private fun findReadyDownloadedApk(context: Context): File? {
        val appCtx = context.applicationContext ?: context
        return downloadedApkFile?.takeIf { it.exists() && isValidApkZipFile(it, minBytes = 100 * 1024L) }
            ?: File(appCtx.cacheDir, "Nelitv-update.apk").takeIf { it.exists() && isValidApkZipFile(it, minBytes = 100 * 1024L) }
            ?: appCtx.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
                ?.let { File(it, "Nelitv-update.apk") }
                ?.takeIf { it.exists() && isValidApkZipFile(it, minBytes = 100 * 1024L) }
    }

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
                val buf = ByteArray(APK_STREAM_BUFFER_SIZE_BYTES)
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
        // Check persisted SharedPreferences cache first so we NEVER re-hash an 80MB installed APK across launches!
        val appCtx = ctx.applicationContext ?: ctx
        runCatching {
            val prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val savedTime = prefs.getLong(KEY_CACHED_INSTALLED_APK_UPDATE_TIME_MS, -1L)
            val savedHash = prefs.getString(KEY_CACHED_INSTALLED_APK_SHA256, "").orEmpty()
            if (savedHash.isNotBlank() && savedTime == currentUpdateMs) {
                cachedInstalledApkSha256 = savedHash
                cachedInstalledApkUpdateTimeMs = currentUpdateMs
                return savedHash
            }
        }
        // CRITICAL ANR GUARD: Never read & SHA-256 hash an 80-120MB APK on the Main UI thread!
        if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) {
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
            runCatching {
                appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    .edit()
                    .putString(KEY_CACHED_INSTALLED_APK_SHA256, hash)
                    .putLong(KEY_CACHED_INSTALLED_APK_UPDATE_TIME_MS, currentUpdateMs)
                    .apply()
            }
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
     * Returns the effective installed version tag for this device, supporting GitHub-tag-driven
     * updates even when `versionName` and `versionCode` in `build.gradle.kts` are unchanged.
     *
     * `KEY_INSTALLED_VERSION_TAG` is ONLY written after a genuinely verified installation
     * (`ACTION_MY_PACKAGE_REPLACED`, increased `PackageInfo.lastUpdateTime`, or exact APK SHA-256 match) —
     * NEVER when downloading or cancelling the installer — so cancelled updates can never be bypassed.
     */
    fun getEffectiveInstalledVersionTag(context: Context? = null): String {
        val ctx = context ?: cachedAppContext
        val realPkgTag = if (ctx != null) {
            getPackageVersionTag(ctx).ifBlank { CURRENT_APP_VERSION_TAG }
        } else {
            CURRENT_APP_VERSION_TAG
        }
        val savedInstalledTag = try {
            ctx?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                ?.getString(KEY_INSTALLED_VERSION_TAG, "")
                .orEmpty()
                .trim()
        } catch (_: Exception) {
            ""
        }
        val resolvedTag = when {
            savedInstalledTag.isBlank() -> realPkgTag
            extractSemanticVersion(savedInstalledTag) != null -> {
                if (isRemoteVersionNewer(savedInstalledTag, realPkgTag)) realPkgTag else savedInstalledTag
            }
            else -> savedInstalledTag
        }
        effectiveInstalledVersionTag = resolvedTag
        return resolvedTag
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
            val pkgVersionCode = getPackageVersionCode(context)
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_INSTALLED_VERSION_TAG, cleanTag)
                .putString(KEY_INSTALLED_RELEASE_FINGERPRINT, fp)
                .putString(KEY_LAST_AUTO_DOWNLOADED_TAG, cleanTag)
                .putLong(KEY_INSTALLED_VERSION_CODE, pkgVersionCode)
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
                .remove(KEY_PENDING_UPDATE_APK_URL)
                .remove(KEY_PENDING_UPDATE_NOTES)
                .putBoolean(KEY_PENDING_AUTO_INSTALL_ON_RETURN, false)
                .apply()
        } catch (_: Exception) {
        }

        // Automatically delete all downloaded update APKs and clear update blocker/notifications so user is never looped
        cleanupAllDownloadedUpdateApks(context)
        NeliAppUpdateDownloadService.stopDownloading(context)
        NeliAppUpdateDownloadService.cancelAllUpdateNotifications(context)
        pendingAutoInstallOnReturn = false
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

        // 0. Build-timestamp guard: ONLY apply for non-numeric or non-newer release tags so a
        // genuinely newer semantic version (e.g. v5.9.4 over v5.9.3) is NEVER blocked by a build clock skew,
        // while non-numeric/re-tagged builds still stay 100% loop-proof.
        val hasStrictlyNewerSemanticVersion = cleanTag.isNotBlank() &&
            extractSemanticVersion(cleanTag) != null &&
            isRemoteVersionNewer(realPkgTag, cleanTag)
        val buildTsRaw = try {
            com.example.BuildConfig.APP_BUILD_TIMESTAMP_MS
        } catch (_: Throwable) {
            0L
        }
        // Ignore invalid/future-skewed compile timestamps (>24h in the future) so real updates are never hidden
        val buildTs = if (buildTsRaw > 0L && buildTsRaw <= System.currentTimeMillis() + 86_400_000L) buildTsRaw else 0L
        val effectiveRemoteEpoch = if (remoteReleaseEpochMs > 0L) remoteReleaseEpochMs else parseIsoTimestampMs(publishedAt)
        if (!hasStrictlyNewerSemanticVersion &&
            buildTs > 0L &&
            effectiveRemoteEpoch > 0L &&
            effectiveRemoteEpoch <= (buildTs + 2 * 60 * 1000L)
        ) {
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

    fun dismissHomepageUpdatePopup(versionTag: String = _releaseInfo.value.versionTag, forceDismiss: Boolean = false) {
        if (_releaseInfo.value.isNewUpdateAvailable && _isMandatoryUpdateRequired.value && !forceDismiss && !isRunningOnSimulatorOrEmulator()) {
            return
        }
        _isMandatoryUpdateRequired.value = false
        _isUserTriggeredPopup.value = false
        dismissedPopupTagInSession = versionTag.trim().ifBlank { _releaseInfo.value.versionTag.trim() }
        _showHomepageUpdatePopup.value = false
    }

    /**
     * Mandatory updates cannot be deferred or dismissed on real devices — users MUST update to use NeliPlay.
     * Only allowed to clear state when running inside simulator/test environments where no real update blocks.
     */
    fun deferUpdateUntilNextLaunch() {
        if (_releaseInfo.value.isNewUpdateAvailable && !isRunningOnSimulatorOrEmulator()) {
            _isMandatoryUpdateRequired.value = true
            _showHomepageUpdatePopup.value = true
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
        val isSimulator = isRunningOnSimulatorOrEmulator()
        if (userInitiated) {
            dismissedPopupTagInSession = null
            _isUserTriggeredPopup.value = true
        }
        // ALL real devices (Phone, Tablet, Android TV) enforce mandatory update with NO close or "Later" option.
        _isMandatoryUpdateRequired.value = !isSimulator
        _showHomepageUpdatePopup.value = userInitiated || !isSimulator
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
        _isMandatoryUpdateRequired.value = !isRunningOnSimulatorOrEmulator()
        _isUserTriggeredPopup.value = true
        _showHomepageUpdatePopup.value = true
    }

    /**
     * Called on every Activity cold start or foreground re-entry.
     * Reconciles the installed APK asynchronously without blocking the UI thread, enforces
     * mandatory updates on ALL devices whenever a genuinely newer release is available,
     * and auto-deletes leftover update APKs once the device is up to date.
     */
    fun onAppEnteredForeground(context: Context) {
        val appCtx = context.applicationContext ?: context
        cachedAppContext = appCtx
        updateDownloadScope.launch {
            runCatching { reconcileInstalledPackageState(appCtx) }
            val info = _releaseInfo.value
            if (info.isNewUpdateAvailable && isUpdateRequiredForRelease(appCtx, info)) {
                val enforceBlock = !isRunningOnSimulatorOrEmulator()
                _isMandatoryUpdateRequired.value = enforceBlock
                _showHomepageUpdatePopup.value = enforceBlock || _isUserTriggeredPopup.value
            } else {
                _isMandatoryUpdateRequired.value = false
                _isUserTriggeredPopup.value = false
                _showHomepageUpdatePopup.value = false
                cleanupAllDownloadedUpdateApks(appCtx)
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
        installedReleaseFingerprint = ""
        pendingAutoInstallOnReturn = false
        lastInstallerLaunchRealtimeMs = 0L
        waitingForInstallPermission = false
        downloadedApkFile = null
        _releaseInfo.value = AppUpdateReleaseInfo()
        _showHomepageUpdatePopup.value = false
        _isMandatoryUpdateRequired.value = false
        _isUserTriggeredPopup.value = false
        _isInAppDownloadComplete.value = false
        _inAppDownloadProgress.value = null
        _inAppDownloadStageLabel.value = ""
        _inAppDownloadBytesInfo.value = ""
        _apkDownloadStatusMessage.value = null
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

            val realInstalledTag = getEffectiveInstalledVersionTag(context)
            val currentPkgVersionCode = getPackageVersionCode(context)
            effectiveInstalledVersionTag = realInstalledTag

            val pendingTag = prefs.getString(KEY_PENDING_UPDATE_TAG, "").orEmpty().trim()
            val pendingApkUrl = prefs.getString(KEY_PENDING_UPDATE_APK_URL, "").orEmpty().trim()
            val pendingNotes = prefs.getString(KEY_PENDING_UPDATE_NOTES, "").orEmpty().trim()
            val savedPkgUpdateTime = prefs.getLong(KEY_LAST_PACKAGE_UPDATE_TIME_MS, 0L)
            val savedPkgVersionCode = prefs.getLong(KEY_INSTALLED_VERSION_CODE, 0L)
            val currentPkgUpdateTime = getPackageLastUpdateTimeMs(context)

            val packageWasJustUpdated = savedPkgUpdateTime > 0L && currentPkgUpdateTime > savedPkgUpdateTime
            val versionCodeIncreased = savedPkgVersionCode > 0L && currentPkgVersionCode > savedPkgVersionCode

            if (packageWasJustUpdated || versionCodeIncreased) {
                // User completed Android PackageInstaller! Mark installed & auto-delete downloaded APKs immediately.
                onPackageReplacedPostInstall(context)
                return
            } else {
                val editor = prefs.edit()
                var changed = false
                if (savedPkgUpdateTime <= 0L && currentPkgUpdateTime > 0L) {
                    editor.putLong(KEY_LAST_PACKAGE_UPDATE_TIME_MS, currentPkgUpdateTime)
                    changed = true
                }
                if (savedPkgVersionCode <= 0L && currentPkgVersionCode > 0L) {
                    editor.putLong(KEY_INSTALLED_VERSION_CODE, currentPkgVersionCode)
                    changed = true
                }
                if (changed) editor.apply()
            }

            var cachedApk = findReadyDownloadedApk(context)

            // Verify any cached APK on disk so an already-installed or corrupted APK can NEVER loop,
            // while ALLOWING same versionCode when a newer GitHub tag ships a newly built APK binary!
            if (cachedApk != null) {
                val appCtx = context.applicationContext ?: context
                val verifyCachedApk: () -> Boolean = {
                    try {
                        if (!isValidApkZipFile(cachedApk!!, minBytes = 100 * 1024L)) {
                            runCatching { cachedApk!!.delete() }
                            cachedApk = null
                            false
                        } else {
                            val conflict = runCatching { inspectApkPackageConflict(appCtx, cachedApk) }.getOrNull()
                            val installedSha = getInstalledApkSha256(appCtx)
                            val cachedSha = computeFileSha256Hex(cachedApk)
                            val isIdenticalOrDowngradeArchive =
                                (installedSha.isNotBlank() && cachedSha.isNotBlank() && installedSha.equals(cachedSha, ignoreCase = true)) ||
                                    (conflict != null && conflict.installedVersionCode > 0L && conflict.archiveVersionCode > 0L &&
                                        conflict.archiveVersionCode < conflict.installedVersionCode)
                            if (isIdenticalOrDowngradeArchive) {
                                val loopTag = pendingTag.ifBlank { _releaseInfo.value.versionTag }.ifBlank { realInstalledTag }
                                markReleaseAsInstalled(
                                    context = appCtx,
                                    versionTag = loopTag,
                                    publishedAt = _releaseInfo.value.publishedAt,
                                    apkUrl = _releaseInfo.value.apkDownloadUrl,
                                    remoteAssetSha256 = cachedSha
                                )
                                cachedApk = null
                                true
                            } else {
                                false
                            }
                        }
                    } catch (_: Exception) {
                        false
                    }
                }

                if (android.os.Looper.myLooper() != android.os.Looper.getMainLooper()) {
                    // Already off the main thread -> verify synchronously to eliminate any UI flash/race!
                    if (verifyCachedApk()) return
                } else {
                    updateDownloadScope.launch { verifyCachedApk() }
                }
            }

            val currentInfo = _releaseInfo.value
            val latestKnownTag = listOfNotNull(
                pendingTag.takeIf { it.isNotBlank() },
                currentInfo.versionTag.takeIf { currentInfo.isNewUpdateAvailable && it.isNotBlank() }
            )
                .firstOrNull { candidateTag ->
                    val satisfied = isReleaseAlreadySatisfiedLocally(
                        context = context,
                        versionTag = candidateTag,
                        publishedAt = currentInfo.publishedAt,
                        apkUrl = currentInfo.apkDownloadUrl.ifBlank { pendingApkUrl },
                        remoteAssetSha256 = currentInfo.remoteAssetSha256,
                        remoteReleaseEpochMs = currentInfo.remoteReleaseEpochMs
                    )
                    if (satisfied) {
                        false
                    } else if (extractSemanticVersion(candidateTag) != null) {
                        isRemoteVersionNewer(realInstalledTag, candidateTag)
                    } else {
                        !candidateTag.removePrefix("v").removePrefix("V")
                            .equals(realInstalledTag.removePrefix("v").removePrefix("V"), ignoreCase = true)
                    }
                }
                .orEmpty()

            if (latestKnownTag.isNotBlank()) {
                val apkReadyOnDisk = cachedApk != null
                if (apkReadyOnDisk) {
                    downloadedApkFile = cachedApk
                    _isInAppDownloadComplete.value = true
                    _inAppDownloadProgress.value = 1.0f
                    _inAppDownloadStageLabel.value = "Downloaded — Tap Install (Sanikisha) ($latestKnownTag)"
                    _inAppDownloadBytesInfo.value = formatMegabytes(cachedApk!!.length())
                } else if (activeDownloadJob?.isActive != true) {
                    _isInAppDownloadComplete.value = false
                }
                _releaseInfo.value = currentInfo.copy(
                    versionTag = latestKnownTag,
                    apkDownloadUrl = currentInfo.apkDownloadUrl.ifBlank {
                        pendingApkUrl.ifBlank {
                            "https://github.com/baynith1/Nelitv/releases/download/$latestKnownTag/Nelitv.apk"
                        }
                    },
                    whatsNewNotes = currentInfo.whatsNewNotes.ifBlank { pendingNotes.ifBlank { DEFAULT_WHATS_NEW_NOTES } },
                    isNewUpdateAvailable = true,
                    statusMessage = if (apkReadyOnDisk) {
                        "Update ($latestKnownTag) downloaded — Tap Install (Sanikisha) to continue."
                    } else {
                        "Mandatory NeliPlay update ($latestKnownTag) is required."
                    }
                )
                val enforceBlock = !isRunningOnSimulatorOrEmulator()
                _isMandatoryUpdateRequired.value = enforceBlock
                if (enforceBlock) {
                    _showHomepageUpdatePopup.value = true
                }
            } else {
                // Real installed APK matches or exceeds all known/pending tags -> genuinely installed!
                if (pendingTag.isNotBlank()) {
                    prefs.edit()
                        .remove(KEY_PENDING_UPDATE_TAG)
                        .remove(KEY_PENDING_UPDATE_FINGERPRINT)
                        .remove(KEY_PENDING_UPDATE_ASSET_SHA256)
                        .remove(KEY_PENDING_UPDATE_APK_URL)
                        .remove(KEY_PENDING_UPDATE_NOTES)
                        .putBoolean(KEY_PENDING_AUTO_INSTALL_ON_RETURN, false)
                        .apply()
                }
                cleanupAllDownloadedUpdateApks(context)
                NeliAppUpdateDownloadService.cancelAllUpdateNotifications(context)
                pendingAutoInstallOnReturn = false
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
                    // Scan ALL published non-draft releases containing a genuine Android .apk asset
                    // and select the release with the HIGHEST semantic version (or newest publish time on tie).
                    var bestCandidateScoreTag: String? = null
                    var bestCandidateEpochMs = -1L
                    for (idx in 0 until arr.length()) {
                        val candidate = arr.optJSONObject(idx) ?: continue
                        if (candidate.optBoolean("draft", false) || candidate.optBoolean("prerelease", false)) {
                            continue
                        }
                        val apkAsset = findBestAndroidApkAsset(candidate) ?: continue
                        val candTag = candidate.optString("tag_name", "").trim()
                        val candName = candidate.optString("name", "").trim()
                        val candSem = extractSemanticVersion(candTag) ?: extractSemanticVersion(candName)
                        val candEpoch = maxOf(
                            parseIsoTimestampEpochMs(apkAsset.second),
                            parseIsoTimestampEpochMs(candidate.optString("published_at", ""))
                        )
                        val isBetter = when {
                            releaseObj == null -> true
                            candSem != null && bestCandidateScoreTag != null -> {
                                when {
                                    isRemoteVersionNewer(bestCandidateScoreTag!!, candSem) -> true
                                    isRemoteVersionNewer(candSem, bestCandidateScoreTag!!) -> false
                                    else -> candEpoch > bestCandidateEpochMs
                                }
                            }
                            candSem != null && bestCandidateScoreTag == null -> true
                            candSem == null && bestCandidateScoreTag != null -> false
                            else -> candEpoch > bestCandidateEpochMs
                        }
                        if (isBetter) {
                            releaseObj = candidate
                            bestApkTriple = apkAsset
                            bestCandidateScoreTag = candSem
                            bestCandidateEpochMs = candEpoch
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
            // - Ignore future-skewed build timestamps (>24h ahead of real time) so real GitHub releases are NEVER suppressed!
            val remoteSemantic = extractSemanticVersion(tagName) ?: extractSemanticVersion(releaseName)
            val hasStrictlyNewerSemantic = remoteSemantic != null && isRemoteVersionNewer(currentVersionTag, remoteSemantic)

            val matchesInstalledSha = assetSha256Digest.isNotBlank() && (
                (installedApkSha256.isNotBlank() && assetSha256Digest.equals(installedApkSha256, ignoreCase = true)) ||
                    (alreadyInstalledAssetSha256.isNotBlank() && assetSha256Digest.equals(alreadyInstalledAssetSha256, ignoreCase = true))
                )
            val safeBuildTs = if (appBuildTimestampMs > 0L && appBuildTimestampMs <= System.currentTimeMillis() + 86_400_000L) {
                appBuildTimestampMs
            } else {
                0L
            }
            val isBuiltAtOrAfterRemoteRelease = !hasStrictlyNewerSemantic &&
                safeBuildTs > 0L &&
                remoteReleaseEpochMs > 0L &&
                remoteReleaseEpochMs <= (safeBuildTs + 2 * 60 * 1000L)
            val matchesInstalledFp = alreadyInstalledFingerprint.isNotBlank() &&
                remoteFingerprint.equals(alreadyInstalledFingerprint, ignoreCase = true)
            val normalizedRemoteTag = tagName.removePrefix("v").removePrefix("V")
            val normalizedCurrentTag = currentVersionTag.removePrefix("v").removePrefix("V")
            val matchesCurrentTagExact = normalizedRemoteTag.equals(normalizedCurrentTag, ignoreCase = true)
            val alreadySatisfied = matchesInstalledSha || isBuiltAtOrAfterRemoteRelease || matchesInstalledFp || matchesCurrentTagExact

            // If this running APK's SHA-256 matches the latest GitHub asset (e.g. fresh install of a GitHub APK
            // whose build.gradle versionName wasn't bumped), record the GitHub tag locally to prevent any loop.
            if (matchesInstalledSha && cachedAppContext != null) {
                runCatching {
                    cachedAppContext?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                        ?.edit()
                        ?.putString(KEY_INSTALLED_VERSION_TAG, tagName)
                        ?.putString(KEY_INSTALLED_RELEASE_FINGERPRINT, remoteFingerprint)
                        ?.putString(KEY_INSTALLED_ASSET_SHA256, assetSha256Digest)
                        ?.apply()
                }
            }

            // 1. Primary check: semantic version from GitHub tag_name OR release title (e.g. "v5.9.4", "6.0")
            val isNewerBySemantic = if (!alreadySatisfied && remoteSemantic != null) {
                isRemoteVersionNewer(currentVersionTag, remoteSemantic)
            } else {
                false
            }

            // 2. Support custom / non-numeric GitHub tags (e.g. "NeliPlay_May2026", "Release-Hotfix-2"):
            // Any new non-numeric GitHub tag that differs from the installed tag and has a newer asset or distinct SHA triggers update!
            val hasDistinctNonEmptySha = assetSha256Digest.isNotBlank() &&
                installedApkSha256.isNotBlank() &&
                !assetSha256Digest.equals(installedApkSha256, ignoreCase = true)
            val isNewerByCustomGitHubTag = !alreadySatisfied &&
                remoteSemantic == null &&
                !matchesCurrentTagExact &&
                (
                    hasDistinctNonEmptySha ||
                        (remoteReleaseEpochMs > 0L && installedPackageUpdateTimeMs > 0L && remoteReleaseEpochMs > (installedPackageUpdateTimeMs + 60_000L))
                    )

            val isNewer = isNewerBySemantic || isNewerByCustomGitHubTag
            val displayPublishedAt = releaseTimestampRaw.ifBlank { publishedDate }
            val resolvedUpToDateTag = if (matchesInstalledSha) tagName else currentVersionTag

            val statusMsg = if (isNewer) {
                "New NeliPlay update ($tagName) is ready to install."
            } else {
                "You are on the latest version ($resolvedUpToDateTag) • Auto-Update Active"
            }

            val parsed = AppUpdateReleaseInfo(
                versionTag = if (isNewer) tagName else resolvedUpToDateTag,
                releaseTitle = if (isNewer) releaseName else "NeliPlay $resolvedUpToDateTag Official Release",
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

        // Query /releases?per_page=20 FIRST with cache-busting timestamp so GitHub/CDN always returns
        // the latest genuine Android APK release immediately after upload.
        val cacheBust = System.currentTimeMillis()
        val endpoints = listOf(
            "$GITHUB_ALL_RELEASES_API_URL?per_page=20&t=$cacheBust",
            "$GITHUB_LATEST_RELEASE_API_URL?t=$cacheBust"
        )

        var updatedInfo: AppUpdateReleaseInfo? = null
        var githubReachedSuccessfully = false
        for (url in endpoints) {
            try {
                val req = Request.Builder()
                    .url(url)
                    .header("Accept", "application/vnd.github+json")
                    .header("Cache-Control", "no-cache, no-store")
                    .header("Pragma", "no-cache")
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

        // Validate any cached APK on disk: allow archiveVersionCode >= installedVersionCode so
        // GitHub tag-only updates work seamlessly without requiring build.gradle versionCode bumps,
        // while rejecting downgrades, signature mismatches, and identical already-installed binaries.
        val rawCachedApk = File(context.cacheDir, "Nelitv-update.apk").takeIf {
            it.exists() && isValidApkZipFile(it, minBytes = 100 * 1024L)
        }
        val cachedApk = if (rawCachedApk != null && finalInfo.isNewUpdateAvailable) {
            val conflict = runCatching { inspectApkPackageConflict(context, rawCachedApk, finalInfo.versionTag) }.getOrNull()
            val cachedSha = computeFileSha256Hex(rawCachedApk)
            val isSameBinary = installedSha256.isNotBlank() && cachedSha.isNotBlank() &&
                installedSha256.equals(cachedSha, ignoreCase = true)
            val validInstallableArchive = conflict != null &&
                conflict.archivePackageName.equals(context.packageName, ignoreCase = true) &&
                !conflict.hasSignatureConflict &&
                !isSameBinary &&
                (conflict.installedVersionCode <= 0L || conflict.archiveVersionCode >= conflict.installedVersionCode)
            if (validInstallableArchive) {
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
        val isStrictVersionCodeDowngrade = installedVersionCode > 0L && archiveVersionCode > 0L && archiveVersionCode < installedVersionCode
        val isTagNotNewer = extractSemanticVersion(targetVersionTag) != null && !isRemoteVersionNewer(currentTag, targetVersionTag)
        val versionDowngradeOrSame = isStrictVersionCodeDowngrade || isTagNotNewer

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
        _inAppDownloadStageLabel.value = "Downloading in background..."
        _apkDownloadStatusMessage.value = "Downloading NeliPlay $cleanTag in background..."
        NeliAppUpdateDownloadService.startDownloading(
            context = appContext,
            versionTag = cleanTag,
            progressPercent = 2,
            detailText = "Connecting..."
        )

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

                                // Compute SHA-256 inline while streaming (zero extra 80MB disk re-read after download!)
                                val inlineDigest = if (!isResumedPartial) {
                                    runCatching { MessageDigest.getInstance("SHA-256") }.getOrNull()
                                } else null
                                var lastNotificationUpdateMs = 0L

                                body.byteStream().use { input ->
                                    java.io.BufferedOutputStream(
                                        FileOutputStream(partFile, /* append = */ isResumedPartial),
                                        APK_STREAM_BUFFER_SIZE_BYTES
                                    ).use { output ->
                                        val buffer = ByteArray(APK_STREAM_BUFFER_SIZE_BYTES)
                                        while (true) {
                                            val read = input.read(buffer)
                                            if (read == -1) break
                                            output.write(buffer, 0, read)
                                            inlineDigest?.update(buffer, 0, read)
                                            downloadedBytes += read

                                            val now = System.currentTimeMillis()
                                            if (now - lastUiUpdateMs >= 200L) {
                                                lastUiUpdateMs = now
                                                val shouldNotifyBar = (now - lastNotificationUpdateMs) >= 600L
                                                if (totalBytes > 0L) {
                                                    val fraction = (downloadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0.03f, 0.96f)
                                                    val infoText = "${formatMegabytes(downloadedBytes)} / ${formatMegabytes(totalBytes)}"
                                                    _inAppDownloadProgress.value = fraction
                                                    _inAppDownloadBytesInfo.value = infoText
                                                    if (shouldNotifyBar) {
                                                        lastNotificationUpdateMs = now
                                                        NeliAppUpdateDownloadService.updateProgress(
                                                            context = appContext,
                                                            versionTag = cleanTag,
                                                            progressPercent = (fraction * 100f).toInt(),
                                                            detailText = infoText
                                                        )
                                                    }
                                                } else {
                                                    val synthetic = (0.15f + (downloadedBytes.toFloat() / (45f * 1024f * 1024f))).coerceIn(0.15f, 0.92f)
                                                    val infoText = formatMegabytes(downloadedBytes)
                                                    _inAppDownloadProgress.value = synthetic
                                                    _inAppDownloadBytesInfo.value = infoText
                                                    if (shouldNotifyBar) {
                                                        lastNotificationUpdateMs = now
                                                        NeliAppUpdateDownloadService.updateProgress(
                                                            context = appContext,
                                                            versionTag = cleanTag,
                                                            progressPercent = (synthetic * 100f).toInt(),
                                                            detailText = infoText
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                        output.flush()
                                    }
                                }

                                // Seed SHA-256 cache immediately from our inline digest so post-download verification is instant!
                                val inlineComputedSha = inlineDigest?.digest()?.joinToString("") { "%02x".format(it) }.orEmpty()
                                if (inlineComputedSha.isNotBlank() && partFile.exists()) {
                                    cachedFileSha256Entry = "${partFile.absolutePath}:${partFile.length()}:${partFile.lastModified()}" to inlineComputedSha
                                }

                                _inAppDownloadStageLabel.value = "Verifying APK integrity..."
                                _inAppDownloadProgress.value = 0.98f

                                if (verifyApkFileIntegrity(
                                        file = partFile,
                                        expectedSha256 = expectedRemoteSha,
                                        minBytes = 100 * 1024L
                                    )
                                ) {
                                    // Verify package name, signing certificate, and non-downgrade ONCE and cache for instant install!
                                    val conflict = runCatching { inspectApkPackageConflict(appContext, partFile, cleanTag) }.getOrNull()
                                    val installedSha = getInstalledApkSha256(appContext)
                                    val downloadedSha = inlineComputedSha.ifBlank { computeFileSha256Hex(partFile) }
                                    val sameBinary = installedSha.isNotBlank() &&
                                        downloadedSha.isNotBlank() &&
                                        installedSha.equals(downloadedSha, ignoreCase = true)
                                    val isStrictDowngrade = conflict != null &&
                                        conflict.installedVersionCode > 0L &&
                                        conflict.archiveVersionCode > 0L &&
                                        conflict.archiveVersionCode < conflict.installedVersionCode
                                    val currentEffectiveTag = getEffectiveInstalledVersionTag(appContext)

                                    when {
                                        conflict == null || !conflict.archivePackageName.equals(appContext.packageName, ignoreCase = true) -> {
                                            partFile.delete()
                                            lastErrorMsg = "Downloaded APK belongs to a different package and cannot be installed."
                                        }
                                        sameBinary -> {
                                            // Exact same APK binary is already installed on this device -> mark GitHub tag installed (zero loop!)
                                            partFile.delete()
                                            NeliAppUpdateDownloadService.stopDownloading(appContext)
                                            markReleaseAsInstalled(
                                                context = appContext,
                                                versionTag = cleanTag,
                                                publishedAt = _releaseInfo.value.publishedAt,
                                                apkUrl = _releaseInfo.value.apkDownloadUrl,
                                                remoteAssetSha256 = downloadedSha
                                            )
                                            return@launch
                                        }
                                        isStrictDowngrade -> {
                                            partFile.delete()
                                            lastErrorMsg = "Release $cleanTag APK has an older versionCode than installed ($currentEffectiveTag)."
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
                                            val finalKey = "${targetApkFile.absolutePath}:${targetApkFile.length()}:${targetApkFile.lastModified()}"
                                            if (downloadedSha.isNotBlank()) {
                                                cachedFileSha256Entry = finalKey to downloadedSha
                                            }
                                            cachedVerifiedApkConflictEntry = finalKey to conflict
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
                    NeliAppUpdateDownloadService.stopDownloading(appContext)
                    _inAppDownloadProgress.value = 1.0f
                    _isInAppDownloadComplete.value = true
                    _inAppDownloadStageLabel.value = "Verified! Opening Android installer..."
                    _inAppDownloadBytesInfo.value = formatMegabytes(targetApkFile.length())
                    _apkDownloadStatusMessage.value =
                        "NeliPlay $cleanTag verified! Tap Sanikisha / Install to finish updating."

                    val pendingFp = buildReleaseFingerprint(
                        cleanTag,
                        _releaseInfo.value.publishedAt,
                        _releaseInfo.value.apkDownloadUrl.ifBlank { directApkUrl }
                    )
                    val pendingAssetSha = _releaseInfo.value.remoteAssetSha256
                        .ifBlank { computeFileSha256Hex(targetApkFile) }
                    val currentPkgUpdateTime = getPackageLastUpdateTimeMs(appContext)
                    val currentPkgVersionCode = getPackageVersionCode(appContext)
                    val finishedOutsideApp = !isAppInForeground
                    pendingAutoInstallOnReturn = finishedOutsideApp
                    try {
                        appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                            .edit()
                            .putString(KEY_PENDING_UPDATE_TAG, cleanTag)
                            .putString(KEY_PENDING_UPDATE_FINGERPRINT, pendingFp)
                            .putString(KEY_PENDING_UPDATE_APK_URL, _releaseInfo.value.apkDownloadUrl.ifBlank { directApkUrl })
                            .putString(KEY_PENDING_UPDATE_NOTES, _releaseInfo.value.whatsNewNotes)
                            .putLong(KEY_INSTALLED_VERSION_CODE, currentPkgVersionCode)
                            .putBoolean(KEY_PENDING_AUTO_INSTALL_ON_RETURN, finishedOutsideApp)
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

                    if (finishedOutsideApp) {
                        // User left the app while downloading -> immediately alert via high-priority notification
                        // AND attempt direct installer launch where Android OS permits it; returning to NeliPlay also
                        // auto-launches the installer immediately.
                        NeliAppUpdateDownloadService.showInstallReadyNotification(appContext, cleanTag)
                        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
                            withContext(Dispatchers.Main) {
                                runCatching { installDownloadedApkNow(appContext) }
                            }
                        }
                    } else {
                        NeliAppUpdateDownloadService.cancelReadyNotification(appContext)
                        withContext(Dispatchers.Main) {
                            val hostActivity = activeActivityRef?.get()?.takeIf { !it.isFinishing && !it.isDestroyed }
                            installDownloadedApkNow(hostActivity ?: context)
                        }
                    }
                } else {
                    NeliAppUpdateDownloadService.stopDownloading(appContext)
                    _inAppDownloadProgress.value = null
                    _isInAppDownloadComplete.value = false
                    _inAppDownloadStageLabel.value = ""
                    _inAppDownloadBytesInfo.value = ""
                    _apkDownloadStatusMessage.value = lastErrorMsg
                }
            } catch (e: Exception) {
                NeliAppUpdateDownloadService.stopDownloading(appContext)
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

            // Fast-path cached verification (<15ms if just downloaded!) — avoids re-parsing archive & re-hashing 160MB!
            val candidateCacheKey = "${candidateApk.absolutePath}:${candidateApk.length()}:${candidateApk.lastModified()}"
            val conflict = cachedVerifiedApkConflictEntry
                ?.takeIf { it.first == candidateCacheKey }
                ?.second
                ?: runCatching { inspectApkPackageConflict(appCtx, candidateApk) }.getOrNull()
                    ?.also { cachedVerifiedApkConflictEntry = candidateCacheKey to it }
            val installedSha = getInstalledApkSha256(appCtx)
            val downloadedSha = computeFileSha256Hex(candidateApk)
            val isIdenticalApkBinary = installedSha.isNotBlank() &&
                downloadedSha.isNotBlank() &&
                installedSha.equals(downloadedSha, ignoreCase = true)
            val isArchiveDowngradeByCode = conflict != null &&
                conflict.installedVersionCode > 0L &&
                conflict.archiveVersionCode > 0L &&
                conflict.archiveVersionCode < conflict.installedVersionCode

            val currentEffectiveTag = getEffectiveInstalledVersionTag(appCtx)
            val isArchiveNewerOrEqual = conflict == null ||
                conflict.installedVersionCode <= 0L ||
                conflict.archiveVersionCode <= 0L ||
                conflict.archiveVersionCode >= conflict.installedVersionCode
            val isAllowedToInstall = !isIdenticalApkBinary &&
                !isArchiveDowngradeByCode &&
                isArchiveNewerOrEqual
            if (!isAllowedToInstall) {
                if (isIdenticalApkBinary) {
                    markReleaseAsInstalled(
                        context = appCtx,
                        versionTag = cleanTag,
                        publishedAt = _releaseInfo.value.publishedAt,
                        apkUrl = _releaseInfo.value.apkDownloadUrl,
                        remoteAssetSha256 = downloadedSha
                    )
                    _apkDownloadStatusMessage.value =
                        "You already have this exact NeliPlay build ($currentEffectiveTag) installed."
                } else {
                    cleanupAllDownloadedUpdateApks(appCtx)
                    downloadedApkFile = null
                    _isInAppDownloadComplete.value = false
                    _inAppDownloadProgress.value = null
                    _inAppDownloadStageLabel.value = ""
                    _inAppDownloadBytesInfo.value = ""
                    _apkDownloadStatusMessage.value =
                        "Downloaded APK has an older versionCode than installed ($currentEffectiveTag)."
                }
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
                val currentPkgVersionCode = getPackageVersionCode(appCtx)
                appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    .edit()
                    .putString(KEY_PENDING_UPDATE_TAG, cleanTag)
                    .putString(KEY_PENDING_UPDATE_FINGERPRINT, pendingFp)
                    .putString(KEY_PENDING_UPDATE_APK_URL, _releaseInfo.value.apkDownloadUrl)
                    .putString(KEY_PENDING_UPDATE_NOTES, _releaseInfo.value.whatsNewNotes)
                    .putLong(KEY_INSTALLED_VERSION_CODE, currentPkgVersionCode)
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
                // Always prefer the active foreground Activity so Android 12-16 never blocks the Sanikisha popup!
                val launchContext: Context = activeActivityRef?.get()
                    ?.takeIf { !it.isFinishing && !it.isDestroyed }
                    ?: (context as? android.app.Activity)?.takeIf { !it.isFinishing && !it.isDestroyed }
                    ?: context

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
                            if (launchContext !is android.app.Activity) {
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            }
                        }
                        launchContext.startActivity(permIntent)
                    } catch (_: Exception) {
                        try {
                            val secIntent = Intent(Settings.ACTION_SECURITY_SETTINGS).apply {
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            }
                            launchContext.startActivity(secIntent)
                        } catch (e2: Exception) {
                            android.util.Log.w("NeliAppUpdateManager", "Could not open unknown sources settings: ${e2.message}")
                        }
                    }
                    return@withContext
                }

                waitingForInstallPermission = false
                pendingAutoInstallOnReturn = false
                NeliAppUpdateDownloadService.cancelReadyNotification(appCtx)
                lastInstallerLaunchRealtimeMs = android.os.SystemClock.elapsedRealtime()
                _apkDownloadStatusMessage.value = "Opening Android installer (Sanikisha) for NeliPlay $cleanTag..."
                val installResult = installerBridge.launchInstall(launchContext, candidateApk, cleanTag)
                installResult.onFailure { e ->
                    lastInstallerLaunchRealtimeMs = 0L
                    android.util.Log.e("NeliAppUpdateManager", "PackageInstaller launch failed: ${e.message}", e)
                    _apkDownloadStatusMessage.value =
                        "Could not open Android installer: ${e.message}. Tap Install Update (Sanikisha) to retry."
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
