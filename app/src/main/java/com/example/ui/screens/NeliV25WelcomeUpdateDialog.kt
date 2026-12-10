package com.example.ui.screens

import android.Manifest
import android.content.Context
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.notifications.NeliNotificationScheduler
import com.example.ui.theme.NeliGold
import com.example.ui.theme.NeliLogoButtonBrush
import com.example.ui.theme.NeliLogoGradientBrush
import com.example.ui.theme.NeliMagenta
import com.example.ui.theme.NeliNeonCyan
import com.example.ui.theme.NeliTextSecondary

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
 * Welcome & New Update Popup Dialog for NeliPlay:
 * - Automatically shows on first launch AND once on every newly installed app update (new versionCode / versionName).
 * - Prompts for notification permission so sound-enabled new movie, AI drama & Swahili alerts arrive smoothly.
 */
@Composable
fun NeliV25WelcomeUpdateDialog() {
    val context = LocalContext.current
    val prefs = remember(context) { context.getSharedPreferences(PREFS_WELCOME, Context.MODE_PRIVATE) }
    val currentVersionStamp = remember(context) { resolveInstalledWelcomeVersionStamp(context) }

    var isVisible by remember(currentVersionStamp) {
        mutableStateOf(
            shouldShowWelcomePopupForVersion(
                lastSeenVersionStamp = prefs.getString(KEY_LAST_SEEN_WELCOME_VERSION, null),
                currentVersionStamp = currentVersionStamp
            )
        )
    }
    var notificationPermissionRequested by remember { mutableStateOf(false) }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ ->
        notificationPermissionRequested = true
        NeliNotificationScheduler.scheduleAllDailyNotifications(context)
    }

    if (!isVisible) return

    val dismissDialog = {
        prefs.edit().putString(KEY_LAST_SEEN_WELCOME_VERSION, currentVersionStamp).apply()
        NeliNotificationScheduler.scheduleAllDailyNotifications(context)
        isVisible = false
    }

    Dialog(
        onDismissRequest = dismissDialog,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 24.dp)
                .widthIn(max = 460.dp)
                .testTag("neli_v25_welcome_dialog"),
            shape = RoundedCornerShape(24.dp),
            color = Color(0xFF0A0A0E)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .border(
                        width = 1.5.dp,
                        brush = NeliLogoGradientBrush,
                        shape = RoundedCornerShape(24.dp)
                    )
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Header with NeliPlay logo accent & close button
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .background(NeliLogoButtonBrush),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.PlayArrow,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(26.dp)
                            )
                        }
                        Column {
                            Text(
                                text = "Karibu NeliPlay!",
                                color = Color.White,
                                fontSize = 20.sp,
                                fontWeight = FontWeight.Black
                            )
                            Text(
                                text = "Movies, Series, AI Dramas & Live TV",
                                color = NeliNeonCyan,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }

                    IconButton(onClick = dismissDialog) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Close",
                            tint = NeliTextSecondary
                        )
                    }
                }

                // Feature Highlights
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color(0xFF13131A))
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    FeatureHighlightRow(
                        icon = Icons.Default.Movie,
                        iconTint = NeliMagenta,
                        title = "International Movies & 9:16 AI Dramas",
                        subtitle = "Fresh English-titled blockbusters, trending series, and vertical short dramas updated daily."
                    )
                    FeatureHighlightRow(
                        icon = Icons.Default.CheckCircle,
                        iconTint = NeliGold,
                        title = "100% Free Cinema & Live TV",
                        subtitle = "Stream smoothly on Mobile and Android TV with zero subscription required."
                    )
                    FeatureHighlightRow(
                        icon = Icons.Default.Download,
                        iconTint = NeliNeonCyan,
                        title = "Offline Downloads Anytime",
                        subtitle = "Save movies and short drama episodes directly to watch offline."
                    )
                }

                // Notification Permission Callout
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color(0xFF141824))
                        .border(1.dp, NeliNeonCyan.copy(alpha = 0.28f), RoundedCornerShape(14.dp))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.NotificationsActive,
                            contentDescription = null,
                            tint = NeliGold,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "Allow NeliPlay Alerts",
                            color = Color.White,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Text(
                        text = "Get instant sound alerts whenever new movies, Swahili narrated releases, and AI dramas drop on NeliPlay.",
                        color = Color(0xFFB4C2DC),
                        fontSize = 11.5.sp,
                        lineHeight = 15.5.sp
                    )
                }

                // Action Buttons
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !notificationPermissionRequested) {
                        Button(
                            onClick = {
                                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0066FF)),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("welcome_allow_notification_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.NotificationsActive,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Allow Notifications",
                                color = Color.White,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    Button(
                        onClick = dismissDialog,
                        colors = ButtonDefaults.buttonColors(containerColor = NeliMagenta),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("welcome_get_started_button")
                    ) {
                        Text(
                            text = "Start Watching on NeliPlay",
                            color = Color.White,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FeatureHighlightRow(
    icon: ImageVector,
    iconTint: Color,
    title: String,
    subtitle: String
) {
    Row(
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = iconTint,
            modifier = Modifier
                .size(18.dp)
                .padding(top = 2.dp)
        )
        Column {
            Text(
                text = title,
                color = Color.White,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = subtitle,
                color = NeliTextSecondary,
                fontSize = 11.sp,
                lineHeight = 15.sp
            )
        }
    }
}
