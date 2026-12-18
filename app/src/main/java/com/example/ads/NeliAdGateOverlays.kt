package com.example.ads

import android.app.Activity
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.NeliBorder
import com.example.ui.theme.NeliGenreCyan
import com.example.ui.theme.NeliMagenta
import com.example.ui.theme.NeliSurface
import com.example.ui.theme.NeliTextPrimary
import com.example.ui.theme.NeliTextSecondary
import kotlinx.coroutines.delay

/**
 * Global Ad Gate Host mounted at root inside MainActivity:
 * 1. Tracks 20 minutes of active usage and prompts non-exempt users with "Watch an ad to continue watching".
 * 2. Shows the 5-content / 24h download limit dialog offering "Watch Ad & Download" for extra downloads.
 * Free-forever emails, Admin, VIP, and Android TV never see either prompt.
 */
@Composable
fun NeliGlobalAdGatesHost(
    isAppForegroundActive: Boolean = true
) {
    val context = LocalContext.current
    val activity = remember(context) { NeliAdManager.findActivity(context) }
    val isUsageGateOpen by NeliAdManager.isUsageContinueAdRequired.collectAsState()
    val pendingDownloadGate by NeliAdManager.pendingDownloadGate.collectAsState()
    val isAdCurrentlyDisplaying by NeliAdManager.isAdCurrentlyDisplaying.collectAsState()
    var isLaunchingAd by remember { mutableStateOf(false) }

    LaunchedEffect(isAdCurrentlyDisplaying) {
        if (!isAdCurrentlyDisplaying && isLaunchingAd) {
            isLaunchingAd = false
        }
    }

    // 20-minute active usage ticker (ticks every 15 seconds while in foreground)
    LaunchedEffect(isAppForegroundActive) {
        if (!isAppForegroundActive) return@LaunchedEffect
        while (true) {
            delay(15_000L)
            NeliAdManager.recordActiveAppUsageTick(context, 15_000L)
        }
    }

    // Never keep a full-screen Compose overlay mounted while a Unity interstitial/rewarded ad is showing
    if (isAdCurrentlyDisplaying) {
        return
    }

    // 1. Download Limit Gate (5 free downloads per 24 hours; watch 1 ad for each extra download)
    val dlGate = pendingDownloadGate
    if (dlGate != null) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xCC06070E))
                .padding(24.dp)
                .testTag("download_quota_ad_gate_overlay"),
            contentAlignment = Alignment.Center
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 420.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .background(NeliSurface)
                    .border(1.dp, NeliBorder, RoundedCornerShape(22.dp))
                    .padding(22.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(52.dp)
                        .clip(CircleShape)
                        .background(NeliMagenta.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Download,
                        contentDescription = null,
                        tint = NeliMagenta,
                        modifier = Modifier.size(28.dp)
                    )
                }

                Text(
                    text = "Daily Download Limit Reached (${dlGate.limitCount}/${dlGate.limitCount})",
                    color = NeliTextPrimary,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.ExtraBold,
                    textAlign = TextAlign.Center
                )

                Text(
                    text = "You have used your ${dlGate.limitCount} free downloads for today. Watch a short ad to unlock \"${dlGate.contentTitle}\", or wait ${dlGate.resetCountdownLabel} for your ${dlGate.limitCount} free downloads to reset.",
                    color = NeliTextSecondary,
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                    textAlign = TextAlign.Center
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = { NeliAdManager.clearPendingDownloadGate() },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("download_gate_cancel_button")
                    ) {
                        Text(
                            text = "Cancel",
                            color = NeliTextSecondary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    Button(
                        enabled = !isLaunchingAd,
                        onClick = {
                            isLaunchingAd = true
                            val callback = dlGate.onProceedDownload
                            val isSeries = dlGate.isSeries
                            NeliAdManager.showDownloadRewardedAd(
                                activity = activity as? Activity,
                                isSeries = isSeries,
                                onProceed = {
                                    isLaunchingAd = false
                                    NeliAdManager.clearPendingDownloadGate()
                                    callback()
                                },
                                onSkipped = {
                                    isLaunchingAd = false
                                    Toast.makeText(
                                        context,
                                        "Finish watching the ad to unlock this download.",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }
                            )
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = NeliMagenta),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1.35f)
                            .height(48.dp)
                            .testTag("download_gate_watch_ad_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.PlayArrow,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "Watch Ad & Download",
                            color = Color.White,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1
                        )
                    }
                }
            }
        }
        return
    }

    // 2. 20-Minute Active Usage Rewarded Break
    if (isUsageGateOpen && NeliAdManager.isAdsAllowed(context)) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xD805060C))
                .padding(24.dp)
                .testTag("usage_20min_ad_gate_overlay"),
            contentAlignment = Alignment.Center
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 400.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .background(NeliSurface)
                    .border(1.dp, NeliGenreCyan.copy(alpha = 0.45f), RoundedCornerShape(22.dp))
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(54.dp)
                        .clip(CircleShape)
                        .background(NeliGenreCyan.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.PlayArrow,
                        contentDescription = null,
                        tint = NeliGenreCyan,
                        modifier = Modifier.size(30.dp)
                    )
                }

                Text(
                    text = "Watch an Ad to Continue Watching",
                    color = NeliTextPrimary,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.ExtraBold,
                    textAlign = TextAlign.Center
                )

                Text(
                    text = "Support free streaming on NeliPlay by watching a quick rewarded ad to unlock another 20 minutes of uninterrupted watching.",
                    color = NeliTextSecondary,
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                    textAlign = TextAlign.Center
                )

                Button(
                    enabled = !isLaunchingAd,
                    onClick = {
                        isLaunchingAd = true
                        NeliAdManager.showContinueWatchingRewardedAd(
                            activity = activity as? Activity,
                            onContinueGranted = {
                                isLaunchingAd = false
                                NeliAdManager.reset20MinUsageTimer()
                            },
                            onAdSkipped = {
                                isLaunchingAd = false
                                Toast.makeText(
                                    context,
                                    "Complete the ad to continue watching.",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        )
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = NeliMagenta),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("usage_20min_watch_ad_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.PlayArrow,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Watch Ad & Continue",
                        color = Color.White,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
            }
        }
    }
}
