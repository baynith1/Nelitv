package com.example.ui.screens

import android.content.Context
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import com.example.notifications.NeliNotificationScheduler

private const val PREFS_WELCOME = "neli_v25_welcome_prefs"
private const val KEY_LAST_SEEN_WELCOME_VERSION = "seen_neliplay_welcome_version_stamp"

internal fun shouldShowWelcomePopupForVersion(
    lastSeenVersionStamp: String?,
    currentVersionStamp: String
): Boolean {
    val cleanCurrent = currentVersionStamp.trim()
    if (cleanCurrent.isBlank()) return false
    return !lastSeenVersionStamp.orEmpty().trim().equals(cleanCurrent, ignoreCase = true)
}

internal fun resolveInstalledWelcomeVersionStamp(context: Context): String {
    return try {
        val pkg = context.packageManager.getPackageInfo(context.packageName, 0)
        val vCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            pkg.longVersionCode
        } else {
            @Suppress("DEPRECATION")
            pkg.versionCode.toLong()
        }
        val vName = pkg.versionName?.trim().orEmpty().ifBlank { "2.5" }
        "${vCode}_$vName"
    } catch (_: Exception) {
        "25_2.5"
    }
}

/**
 * Silent cold-start marker for installed version & notification scheduler so Home launches smoothly without a blocking dialog.
 */
@Composable
fun NeliV25WelcomeUpdateDialog() {
    val context = LocalContext.current

    LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(3_500L)
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            runCatching {
                val appCtx = context.applicationContext ?: context
                val currentVersionStamp = resolveInstalledWelcomeVersionStamp(appCtx)
                val prefs = appCtx.getSharedPreferences(PREFS_WELCOME, Context.MODE_PRIVATE)
                if (shouldShowWelcomePopupForVersion(prefs.getString(KEY_LAST_SEEN_WELCOME_VERSION, null), currentVersionStamp)) {
                    prefs.edit().putString(KEY_LAST_SEEN_WELCOME_VERSION, currentVersionStamp).apply()
                }
                NeliNotificationScheduler.scheduleAllDailyNotifications(appCtx)
            }
        }
    }
}
