package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.HighQuality
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Policy
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.SignalCellularAlt
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.SupportAgent
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.CachePolicy
import coil.request.ImageRequest
import androidx.compose.material.icons.filled.CloudSync
import com.example.data.ContinueWatchingEntry
import com.example.data.HongniuApiService
import com.example.data.MediaContentRepository
import com.example.data.NeliAppUpdateManager
import com.example.data.NeliWatchProgressManager
import com.example.data.NeliWebBackendClient
import com.example.data.local.FirebaseConfigEntity
import com.example.data.local.UserAccountEntity
import com.example.data.local.WatchlistItemEntity
import com.example.ui.theme.NeliBackground
import com.example.ui.theme.NeliBorder
import com.example.ui.theme.NeliGenreCyan
import com.example.ui.theme.NeliGold
import com.example.ui.theme.NeliLogoButtonBrush
import com.example.ui.theme.NeliLogoGradientBrush
import com.example.ui.theme.NeliMagenta
import com.example.ui.theme.NeliSurface
import com.example.ui.theme.NeliSurfaceVariant
import com.example.ui.theme.NeliTextPrimary
import com.example.ui.theme.NeliTextSecondary
import com.example.ui.theme.NeliThemeManager
import com.example.ui.tv.tvGeminiFocusable
import kotlinx.coroutines.launch

/**
 * Neliplay Movie Account Screen:
 * - Google-Only Sign-In (CredentialManager + Firebase Google OAuth fallback; no phone/email/guest clutter).
 * - Cinematic Member Hero Card with Rainbow Avatar Ring, Edit Display Name, Loyalty Pass & Tier.
 * - Interactive 3-column Movie Stats Strip (Watched, My List, Downloads) jumping into Library tabs.
 * - Clean Material 3 grouped settings cards for Playback, Audio, PiP, Theme, Alerts & Updates.
 * - Automatic hardware TV vs Phone detection (no manual TV/Phone mode switch).
 */
@Composable
fun NeliplayMovieAccountScreen(
    currentUser: UserAccountEntity?,
    authError: String?,
    isAuthLoading: Boolean,
    firebaseConfig: FirebaseConfigEntity,
    watchlist: List<WatchlistItemEntity>,
    downloadsCount: Int,
    isPremiumActive: Boolean = false,
    isTvDevice: Boolean = false,
    usernameUpdateMessage: String? = null,
    onSignInWithGoogle: () -> Unit = {},
    onSignOut: () -> Unit,
    onClearAuthError: () -> Unit,
    onUpdateNetworkPreferences: (networkMode: String, allowMobileData: Boolean) -> Unit,
    onResumeContinueWatching: (ContinueWatchingEntry) -> Unit,
    onOpenLibrarySection: (LibrarySectionTab) -> Unit,
    onUpdateUsername: (String) -> Unit = {},
    onClearUsernameUpdateMessage: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    val continueAll by NeliWatchProgressManager.continueWatching.collectAsState()
    val userRatings by NeliWatchProgressManager.userRatings.collectAsState()
    val accountPrefs by NeliWatchProgressManager.preferences.collectAsState()
    val releaseInfo by NeliAppUpdateManager.releaseInfo.collectAsState()
    val hongniuSyncStatus by HongniuApiService.syncStatus.collectAsState()
    val pipelineMetrics by HongniuApiService.pipelineMetrics.collectAsState()
    val failoverState by HongniuApiService.failoverState.collectAsState()
    val loadedCatalog by MediaContentRepository.mediaCatalog.collectAsState()
    var isManualSyncingProvider by remember { mutableStateOf(false) }
    var isCheckingFailover by remember { mutableStateOf(false) }
    var showAdminDiagnostics by rememberSaveable { mutableStateOf(false) }
    var failoverActionNotice by remember { mutableStateOf<String?>(null) }

    val watchedMovies = remember(continueAll) { continueAll.filter { !it.isLiveBroadcast } }
    val loyaltyPoints = remember(watchlist.size, downloadsCount, watchedMovies.size, userRatings.size, isPremiumActive) {
        NeliWatchProgressManager.computeLoyaltyPoints(
            watchlistCount = watchlist.size,
            downloadsCount = downloadsCount,
            continueWatchingCount = watchedMovies.size,
            ratingsCount = userRatings.size,
            isPremium = isPremiumActive
        )
    }
    val loyaltyTier = remember(loyaltyPoints, isPremiumActive) {
        NeliWatchProgressManager.resolveLoyaltyTierLabel(loyaltyPoints, isPremiumActive)
    }

    var activeInfoPage by rememberSaveable { mutableStateOf<AccountInfoPageType?>(null) }
    var showEditNameDialog by rememberSaveable { mutableStateOf(false) }
    var editNameDraft by rememberSaveable(currentUser?.uid, showEditNameDialog) {
        mutableStateOf(currentUser?.realName.orEmpty())
    }
    var isCheckingUpdate by remember { mutableStateOf(false) }

    var selectedQualityMode by remember(firebaseConfig.networkMode) {
        mutableStateOf(firebaseConfig.networkMode.ifBlank { "AUTO_ADAPTIVE" })
    }
    var allowMobileData by remember(firebaseConfig.allowMobileData) {
        mutableStateOf(firebaseConfig.allowMobileData)
    }

    // Sub-page navigation (About / Contact / FAQ / Privacy & Terms)
    val openInfo = activeInfoPage
    if (openInfo != null) {
        val cutoutTop = WindowInsets.displayCutout.asPaddingValues().calculateTopPadding()
        val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
        val safeTop = if (isTvDevice) 4.dp else maxOf(cutoutTop, statusTop, 20.dp)
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(NeliBackground)
                .padding(top = safeTop)
        ) {
            AccountInfoDetailScreen(
                pageType = openInfo,
                onBack = { activeInfoPage = null }
            )
        }
        return
    }

    // Edit Display Name Dialog
    if (showEditNameDialog && currentUser != null) {
        AlertDialog(
            onDismissRequest = { showEditNameDialog = false },
            containerColor = NeliSurface,
            titleContentColor = NeliTextPrimary,
            textContentColor = NeliTextSecondary,
            title = {
                Text("Edit Profile Name", fontWeight = FontWeight.ExtraBold)
            },
            text = {
                OutlinedTextField(
                    value = editNameDraft,
                    onValueChange = { editNameDraft = it },
                    label = { Text("Cinema Display Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (editNameDraft.trim().length >= 2) {
                            onUpdateUsername(editNameDraft.trim())
                            showEditNameDialog = false
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = NeliMagenta)
                ) {
                    Text("Save", color = Color.White, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showEditNameDialog = false }) {
                    Text("Cancel", color = NeliTextSecondary)
                }
            }
        )
    }

    val cutoutTop = WindowInsets.displayCutout.asPaddingValues().calculateTopPadding()
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val safeTop = if (isTvDevice) 8.dp else maxOf(cutoutTop, statusTop, 20.dp) + 8.dp

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(NeliBackground)
            .testTag("neliplay_movie_account_screen"),
        contentPadding = PaddingValues(
            top = safeTop,
            start = 16.dp,
            end = 16.dp,
            bottom = 104.dp
        ),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Screen Title Bar
        item(key = "account_top_title") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "Account",
                        color = NeliTextPrimary,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Black,
                        letterSpacing = (-0.4).sp
                    )
                    Text(
                        text = "Neliplay Cinema Profile & Preferences",
                        color = NeliTextSecondary,
                        fontSize = 12.sp
                    )
                }

                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(NeliSurfaceVariant)
                        .border(1.dp, NeliBorder, RoundedCornerShape(50))
                        .padding(horizontal = 10.dp, vertical = 5.dp)
                ) {
                    Text(
                        text = "v${NeliAppUpdateManager.CURRENT_APP_VERSION_NAME}",
                        color = NeliGenreCyan,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
            }
        }

        // Profile Hero Card (Signed In) OR Clean Google-Only Sign-In Card (Signed Out)
        item(key = "account_profile_or_auth") {
            if (currentUser != null) {
                SignedInMovieProfileCard(
                    user = currentUser,
                    loyaltyTier = loyaltyTier,
                    loyaltyPoints = loyaltyPoints,
                    isPremiumActive = isPremiumActive,
                    usernameUpdateMessage = usernameUpdateMessage,
                    onEditNameClick = {
                        onClearUsernameUpdateMessage()
                        showEditNameDialog = true
                    }
                )
            } else {
                GoogleOnlySignInCard(
                    isLoading = isAuthLoading,
                    authError = authError,
                    onSignInWithGoogle = {
                        onClearAuthError()
                        onSignInWithGoogle()
                    }
                )
            }
        }

        // 3-Column Interactive Movie Stats Strip -> Direct Jump to Library Sub-tabs
        item(key = "account_movie_stats") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                MovieAccountStatTile(
                    icon = Icons.Default.History,
                    label = "Watched",
                    count = watchedMovies.size,
                    accent = NeliMagenta,
                    onClick = { onOpenLibrarySection(LibrarySectionTab.WATCHED) },
                    modifier = Modifier.weight(1f),
                    testTag = "account_stat_watched"
                )
                MovieAccountStatTile(
                    icon = Icons.Default.Bookmark,
                    label = "My List",
                    count = watchlist.size,
                    accent = NeliGold,
                    onClick = { onOpenLibrarySection(LibrarySectionTab.MY_LIST) },
                    modifier = Modifier.weight(1f),
                    testTag = "account_stat_mylist"
                )
                MovieAccountStatTile(
                    icon = Icons.Default.DownloadDone,
                    label = "Downloads",
                    count = downloadsCount,
                    accent = NeliGenreCyan,
                    onClick = { onOpenLibrarySection(LibrarySectionTab.DOWNLOADS) },
                    modifier = Modifier.weight(1f),
                    testTag = "account_stat_downloads"
                )
            }
        }

        // Quick Continue Watching Rail inside Account Profile
        if (watchedMovies.isNotEmpty()) {
            item(key = "account_continue_strip") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Jump Back In",
                            color = NeliTextPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Text(
                            text = "See all",
                            color = NeliMagenta,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.clickable {
                                onOpenLibrarySection(LibrarySectionTab.WATCHED)
                            }
                        )
                    }
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(watchedMovies.take(6), key = { "acc_cw_${it.id}" }) { entry ->
                            AccountContinueMiniCard(
                                entry = entry,
                                onClick = { onResumeContinueWatching(entry) }
                            )
                        }
                    }
                }
            }
        }

        // GROUP 1: Playback, Video Quality & Audio Preferences
        item(key = "account_playback_group") {
            MovieSettingsGroupCard(title = "Playback & Cinema Quality") {
                Column(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.HighQuality,
                            contentDescription = null,
                            tint = NeliMagenta,
                            modifier = Modifier.size(20.dp)
                        )
                        Column {
                            Text(
                                text = "Streaming Video Quality",
                                color = NeliTextPrimary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Choose default resolution for movies & series",
                                color = NeliTextSecondary,
                                fontSize = 11.sp
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf(
                            "AUTO_ADAPTIVE" to "Auto",
                            "HIGH_HD" to "HD 1080p",
                            "LOW_DATA" to "Data Saver"
                        ).forEach { (modeKey, label) ->
                            val selected = selectedQualityMode == modeKey
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .then(
                                        if (selected) Modifier.background(NeliLogoButtonBrush)
                                        else Modifier
                                            .background(NeliSurfaceVariant)
                                            .border(1.dp, NeliBorder, RoundedCornerShape(10.dp))
                                    )
                                    .clickable {
                                        selectedQualityMode = modeKey
                                        onUpdateNetworkPreferences(modeKey, allowMobileData)
                                    }
                                    .padding(vertical = 8.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = label,
                                    color = if (selected) Color.White else NeliTextPrimary,
                                    fontSize = 12.sp,
                                    fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.SemiBold
                                )
                            }
                        }
                    }
                }

                HorizontalDivider(color = NeliBorder.copy(alpha = 0.5f))

                Column(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.RecordVoiceOver,
                            contentDescription = null,
                            tint = NeliGenreCyan,
                            modifier = Modifier.size(20.dp)
                        )
                        Column {
                            Text(
                                text = "Audio Track Preference",
                                color = NeliTextPrimary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Preferred voice narration or original cinema audio",
                                color = NeliTextSecondary,
                                fontSize = 11.sp
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf(
                            "AUTO" to "Auto",
                            "SWAHILI" to "Swahili",
                            "ORIGINAL" to "Original"
                        ).forEach { (prefKey, label) ->
                            val selected = accountPrefs.audioPreference == prefKey
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .then(
                                        if (selected) Modifier.background(NeliMagenta)
                                        else Modifier
                                            .background(NeliSurfaceVariant)
                                            .border(1.dp, NeliBorder, RoundedCornerShape(10.dp))
                                    )
                                    .clickable {
                                        NeliWatchProgressManager.setAudioPreference(context, prefKey)
                                    }
                                    .padding(vertical = 8.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = label,
                                    color = if (selected) Color.White else NeliTextPrimary,
                                    fontSize = 12.sp,
                                    fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.SemiBold
                                )
                            }
                        }
                    }
                }

                HorizontalDivider(color = NeliBorder.copy(alpha = 0.5f))

                MovieSettingsSwitchRow(
                    icon = Icons.Default.SignalCellularAlt,
                    iconTint = NeliGold,
                    title = "Stream on Mobile Data",
                    subtitle = "Allow playback over 4G / 5G mobile networks",
                    checked = allowMobileData,
                    onCheckedChange = { checked ->
                        allowMobileData = checked
                        onUpdateNetworkPreferences(selectedQualityMode, checked)
                    }
                )

                HorizontalDivider(color = NeliBorder.copy(alpha = 0.5f))

                MovieSettingsSwitchRow(
                    icon = Icons.Default.PictureInPictureAlt,
                    iconTint = NeliGenreCyan,
                    title = "Picture-in-Picture (PiP)",
                    subtitle = "Keep watching in a floating window while switching apps",
                    checked = NeliThemeManager.isPipModeAllowed,
                    onCheckedChange = { allowed ->
                        NeliThemeManager.setPipModeAllowed(context, allowed)
                    }
                )
            }
        }

        // GROUP 2: Appearance (Automatic TV/Phone hardware detection — no manual toggle)
        item(key = "account_appearance_group") {
            MovieSettingsGroupCard(title = "Appearance") {
                MovieSettingsSwitchRow(
                    icon = Icons.Default.DarkMode,
                    iconTint = NeliMagenta,
                    title = "Light Cinema Theme",
                    subtitle = NeliThemeManager.currentThemeLabel,
                    checked = NeliThemeManager.isLightMode,
                    onCheckedChange = { light ->
                        NeliThemeManager.setThemeMode(context, light)
                    }
                )
            }
        }

        // GROUP 3: Notifications & App Updates
        item(key = "account_notifications_updates_group") {
            MovieSettingsGroupCard(title = "Notifications & Updates") {
                MovieSettingsSwitchRow(
                    icon = Icons.Default.NotificationsActive,
                    iconTint = NeliGold,
                    title = "New Movie & Series Alerts",
                    subtitle = "Get notified when trending movies drop on Neliplay",
                    checked = accountPrefs.dailyMovieNotificationsEnabled,
                    onCheckedChange = { enabled ->
                        NeliWatchProgressManager.setNotificationToggles(
                            context = context,
                            dailyMovies = enabled
                        )
                    }
                )

                HorizontalDivider(color = NeliBorder.copy(alpha = 0.5f))

                MovieSettingsSwitchRow(
                    icon = Icons.Default.VolumeUp,
                    iconTint = NeliGenreCyan,
                    title = "Notification Sound",
                    subtitle = "Play alert chime for movie reminders",
                    checked = accountPrefs.notificationSoundEnabled,
                    onCheckedChange = { enabled ->
                        NeliWatchProgressManager.setNotificationToggles(
                            context = context,
                            soundEnabled = enabled
                        )
                    }
                )

                HorizontalDivider(color = NeliBorder.copy(alpha = 0.5f))

                MovieSettingsActionRow(
                    icon = Icons.Default.SystemUpdate,
                    iconTint = NeliMagenta,
                    title = if (isCheckingUpdate) "Checking for updates..." else "App Updates (v${NeliAppUpdateManager.CURRENT_APP_VERSION_NAME})",
                    subtitle = releaseInfo.statusMessage.ifBlank { "Tap to check latest Neliplay release" },
                    onClick = {
                        if (!isCheckingUpdate) {
                            isCheckingUpdate = true
                            coroutineScope.launch {
                                try {
                                    NeliAppUpdateManager.checkForUpdates(context, triggeredByUser = true)
                                } finally {
                                    isCheckingUpdate = false
                                }
                            }
                        }
                    }
                )
            }
        }

        // GROUP 3.5: Catalog Refresh + Collapsible Admin Sync & Domain Failover Diagnostics
        item(key = "account_hongniu_provider_group") {
            MovieSettingsGroupCard(title = "Catalog & Provider Controls") {
                val providerTotal = maxOf(hongniuSyncStatus.totalProviderCatalogCount, pipelineMetrics.apiTotalReported)
                val catalogStatusSubtitle = if (providerTotal > 0) {
                    "${loadedCatalog.size} loaded • ${"%,d".format(providerTotal)} total in provider catalog"
                } else if (loadedCatalog.isNotEmpty()) {
                    "${loadedCatalog.size} titles loaded • Tap to refresh fresh movies & series"
                } else {
                    "Tap to refresh fresh movies, series & anime"
                }

                MovieSettingsActionRow(
                    icon = Icons.Default.CloudSync,
                    iconTint = NeliGenreCyan,
                    title = if (isManualSyncingProvider || hongniuSyncStatus.isSyncing) {
                        "Syncing Catalog..."
                    } else {
                        "Refresh Movies & Series"
                    },
                    subtitle = catalogStatusSubtitle,
                    onClick = {
                        if (!isManualSyncingProvider && !hongniuSyncStatus.isSyncing) {
                            isManualSyncingProvider = true
                            coroutineScope.launch {
                                try {
                                    MediaContentRepository.syncHongniuProviderNow(forceRefresh = true)
                                } finally {
                                    isManualSyncingProvider = false
                                }
                            }
                        }
                    }
                )

                HorizontalDivider(color = NeliBorder.copy(alpha = 0.5f))

                MovieSettingsActionRow(
                    icon = Icons.Default.Info,
                    iconTint = NeliGold,
                    title = if (showAdminDiagnostics) "Hide Admin Sync & Domain Failover" else "Admin Sync & Domain Failover",
                    subtitle = "Active: ${failoverState.activeLabel} • Failures: ${failoverState.consecutiveFailures}/${failoverState.failureThreshold}",
                    onClick = { showAdminDiagnostics = !showAdminDiagnostics }
                )

                if (showAdminDiagnostics) {
                    HorizontalDivider(color = NeliBorder.copy(alpha = 0.5f))
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp)
                            .testTag("admin_diagnostics_panel"),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        // Pipeline Funnel Metrics (Stages A-I)
                        Text(
                            text = "Catalogue Pipeline Metrics",
                            color = NeliTextPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(NeliSurfaceVariant)
                                .border(1.dp, NeliBorder, RoundedCornerShape(12.dp))
                                .padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            val funnelLines = listOf(
                                "API Total Reported" to if (pipelineMetrics.apiTotalReported > 0) "%,d".format(pipelineMetrics.apiTotalReported) else "0",
                                "API Pages (Fetched / Total)" to "${pipelineMetrics.apiPagesFetched} / ${pipelineMetrics.apiPageCount}",
                                "Records Received -> Parsed" to "${pipelineMetrics.recordsReceived} -> ${pipelineMetrics.recordsParsed}",
                                "Rejected / Duplicates" to "${pipelineMetrics.recordsRejected} / ${pipelineMetrics.recordsDuplicates}",
                                "Saved New / Updated" to "${pipelineMetrics.recordsSavedNew} / ${pipelineMetrics.recordsUpdated}",
                                "Catalog Loaded (Displayed)" to "${loadedCatalog.size}",
                                "Unmatched TMDB (Retained)" to "${pipelineMetrics.unmatchedTmdbCount}",
                                "With / Without Streams" to "${pipelineMetrics.withPlaybackSourcesCount} / ${pipelineMetrics.withoutPlaybackSourcesCount}",
                                "Failed Pages" to if (pipelineMetrics.failedPages.isEmpty()) "None" else pipelineMetrics.failedPages.joinToString(", ")
                            )
                            funnelLines.forEach { (k, v) ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(text = k, color = NeliTextSecondary, fontSize = 11.5.sp)
                                    Text(text = v, color = NeliTextPrimary, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                            if (pipelineMetrics.rejectedReasons.isNotEmpty()) {
                                Text(
                                    text = "Skipped: " + pipelineMetrics.rejectedReasons.entries.joinToString(", ") { "${it.key}=${it.value}" },
                                    color = NeliGold,
                                    fontSize = 10.5.sp
                                )
                            }
                        }

                        // Admin Sync Action Buttons
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = {
                                    if (!isManualSyncingProvider && !hongniuSyncStatus.isSyncing) {
                                        isManualSyncingProvider = true
                                        coroutineScope.launch {
                                            try {
                                                MediaContentRepository.syncMoreHongniuPages(pagesToFetch = 3, pageSize = 100)
                                            } finally {
                                                isManualSyncingProvider = false
                                            }
                                        }
                                    }
                                },
                                enabled = !isManualSyncingProvider && !hongniuSyncStatus.isSyncing,
                                colors = ButtonDefaults.buttonColors(containerColor = NeliMagenta),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("admin_sync_more_pages_btn")
                            ) {
                                Text("Sync +300", color = Color.White, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                            }
                            OutlinedButton(
                                onClick = {
                                    if (!isManualSyncingProvider && !hongniuSyncStatus.isSyncing) {
                                        isManualSyncingProvider = true
                                        coroutineScope.launch {
                                            try {
                                                MediaContentRepository.syncHongniuRecentUpdates(hours = 24)
                                            } finally {
                                                isManualSyncingProvider = false
                                            }
                                        }
                                    }
                                },
                                enabled = !isManualSyncingProvider && !hongniuSyncStatus.isSyncing,
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("admin_sync_recent_btn")
                            ) {
                                Text("Recent 24h", color = NeliTextPrimary, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                            }
                            if (pipelineMetrics.failedPages.isNotEmpty()) {
                                OutlinedButton(
                                    onClick = {
                                        if (!isManualSyncingProvider) {
                                            isManualSyncingProvider = true
                                            coroutineScope.launch {
                                                try {
                                                    MediaContentRepository.retryFailedHongniuPages()
                                                } finally {
                                                    isManualSyncingProvider = false
                                                }
                                            }
                                        }
                                    },
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                                    shape = RoundedCornerShape(10.dp)
                                ) {
                                    Text("Retry", color = NeliGold, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }

                        HorizontalDivider(color = NeliBorder.copy(alpha = 0.4f))

                        // Domain Failover Status & Controls
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Domain Failover System",
                                color = NeliTextPrimary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text("Auto", color = NeliTextSecondary, fontSize = 11.sp)
                                Switch(
                                    checked = failoverState.autoFailoverEnabled,
                                    onCheckedChange = { HongniuApiService.setAutoFailoverEnabled(it) },
                                    colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = NeliMagenta)
                                )
                            }
                        }

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(NeliSurfaceVariant)
                                .border(1.dp, NeliBorder, RoundedCornerShape(12.dp))
                                .padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text("Active: ${failoverState.activeUrl}", color = NeliGenreCyan, fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("Primary: ${failoverState.primaryUrl}", color = NeliTextSecondary, fontSize = 10.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("Backup: ${failoverState.backupUrl}", color = NeliTextSecondary, fontSize = 10.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                text = "Consecutive Failures: ${failoverState.consecutiveFailures}/${failoverState.failureThreshold}" +
                                    if (failoverState.lastError.isNotBlank()) " • Last Error: ${failoverState.lastError}" else " • Healthy",
                                color = if (failoverState.lastError.isNotBlank()) Color(0xFFFCA5A5) else Color(0xFF34D399),
                                fontSize = 10.5.sp,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (!failoverActionNotice.isNullOrBlank()) {
                                Text(
                                    text = failoverActionNotice!!,
                                    color = NeliGold,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = {
                                    if (!isCheckingFailover) {
                                        isCheckingFailover = true
                                        coroutineScope.launch {
                                            try {
                                                val res = HongniuApiService.testAllProviderEndpoints()
                                                val okCount = res.count { it.reachable }
                                                failoverActionNotice = "Health check: $okCount/${res.size} verified domains online"
                                            } finally {
                                                isCheckingFailover = false
                                            }
                                        }
                                    }
                                },
                                enabled = !isCheckingFailover,
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("admin_check_connection_btn")
                            ) {
                                Text(
                                    if (isCheckingFailover) "Checking..." else "Check Connection",
                                    color = NeliGenreCyan,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            OutlinedButton(
                                onClick = {
                                    if (!isCheckingFailover) {
                                        isCheckingFailover = true
                                        coroutineScope.launch {
                                            try {
                                                val targetKey = if (failoverState.activeKey == "primary_zy2_josn") {
                                                    "backup_zy3_json"
                                                } else {
                                                    "primary_zy2_josn"
                                                }
                                                val sw = HongniuApiService.manualSwitchDomain(targetKey)
                                                failoverActionNotice = if (sw.isSuccess) {
                                                    "Switched active domain to ${HongniuApiService.failoverState.value.activeLabel}"
                                                } else {
                                                    sw.exceptionOrNull()?.message ?: "Switch blocked: target unhealthy"
                                                }
                                            } finally {
                                                isCheckingFailover = false
                                            }
                                        }
                                    }
                                },
                                enabled = !isCheckingFailover,
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("admin_manual_switch_domain_btn")
                            ) {
                                Text(
                                    if (failoverState.activeKey == "primary_zy2_josn") "Switch to Backup" else "Switch to Primary",
                                    color = NeliTextPrimary,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }

                        if (hongniuSyncStatus.endpointHealth.isNotEmpty()) {
                            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                hongniuSyncStatus.endpointHealth.forEach { ep ->
                                    Text(
                                        text = "${if (ep.reachable) "OK" else "FAIL"} • ${ep.label} (${ep.httpStatus}, ${ep.responseTimeMs}ms, ${ep.formatDetected})",
                                        color = if (ep.reachable) Color(0xFF34D399) else Color(0xFFFCA5A5),
                                        fontSize = 10.5.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // GROUP 4: Support, Legal & About Neliplay
        item(key = "account_about_support_group") {
            MovieSettingsGroupCard(title = "Support & About Neliplay") {
                MovieSettingsActionRow(
                    icon = Icons.AutoMirrored.Filled.HelpOutline,
                    iconTint = NeliGold,
                    title = "Help Center & FAQ",
                    subtitle = "Offline downloads, playback tips & common questions",
                    onClick = { activeInfoPage = AccountInfoPageType.HELP_FAQ }
                )
                HorizontalDivider(color = NeliBorder.copy(alpha = 0.5f))
                MovieSettingsActionRow(
                    icon = Icons.Default.SupportAgent,
                    iconTint = NeliGenreCyan,
                    title = "Contact Support",
                    subtitle = "$COMPANY_NAME • $SUPPORT_PHONE",
                    onClick = { activeInfoPage = AccountInfoPageType.CONTACT_US }
                )
                HorizontalDivider(color = NeliBorder.copy(alpha = 0.5f))
                MovieSettingsActionRow(
                    icon = Icons.Default.Info,
                    iconTint = NeliMagenta,
                    title = "About Neliplay",
                    subtitle = "East Africa Cinema & Entertainment • $SERVICE_REGIONS",
                    onClick = { activeInfoPage = AccountInfoPageType.ABOUT_US }
                )
                HorizontalDivider(color = NeliBorder.copy(alpha = 0.5f))
                MovieSettingsActionRow(
                    icon = Icons.Default.Policy,
                    iconTint = Color(0xFFA855F7),
                    title = "Privacy Policy & Terms",
                    subtitle = "Your account privacy and streaming terms",
                    onClick = { activeInfoPage = AccountInfoPageType.PRIVACY_TERMS }
                )
                HorizontalDivider(color = NeliBorder.copy(alpha = 0.5f))
                MovieSettingsActionRow(
                    icon = Icons.Default.Language,
                    iconTint = NeliGenreCyan,
                    title = "Open Neliplay Web",
                    subtitle = NeliWebBackendClient.BASE_URL,
                    onClick = {
                        try {
                            context.startActivity(
                                Intent(Intent.ACTION_VIEW, Uri.parse(NeliWebBackendClient.BASE_URL))
                            )
                        } catch (_: Exception) {
                        }
                    }
                )
            }
        }

        // Sign Out Button (only when signed in)
        if (currentUser != null) {
            item(key = "account_sign_out_btn") {
                OutlinedButton(
                    onClick = onSignOut,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("account_sign_out_button"),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = NeliMagenta)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Logout,
                        contentDescription = "Sign Out",
                        tint = NeliMagenta,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Sign Out of Neliplay",
                        color = NeliMagenta,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
            }
        }
    }
}

@Composable
private fun GoogleOnlySignInCard(
    isLoading: Boolean,
    authError: String?,
    onSignInWithGoogle: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(
                Brush.linearGradient(
                    colors = listOf(NeliSurface, NeliSurfaceVariant)
                )
            )
            .border(1.dp, NeliBorder, RoundedCornerShape(24.dp))
            .padding(horizontal = 20.dp, vertical = 22.dp)
            .testTag("movie_account_signin_card"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Box(
            modifier = Modifier
                .size(58.dp)
                .clip(CircleShape)
                .background(NeliLogoGradientBrush)
                .padding(2.5.dp),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(CircleShape)
                    .background(NeliBackground),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Movie,
                    contentDescription = "Neliplay Cinema Pass",
                    tint = NeliMagenta,
                    modifier = Modifier.size(28.dp)
                )
            }
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = "Sign in to Neliplay",
                color = NeliTextPrimary,
                fontSize = 20.sp,
                fontWeight = FontWeight.Black,
                textAlign = TextAlign.Center
            )
            Text(
                text = "Sync your My List, Watched movies & Downloads securely with your Google account.",
                color = NeliTextSecondary,
                fontSize = 12.5.sp,
                lineHeight = 18.sp,
                textAlign = TextAlign.Center
            )
        }

        if (!authError.isNullOrBlank()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(NeliMagenta.copy(alpha = 0.14f))
                    .border(1.dp, NeliMagenta.copy(alpha = 0.4f), RoundedCornerShape(12.dp))
                    .padding(horizontal = 12.dp, vertical = 9.dp)
            ) {
                Text(
                    text = authError,
                    color = NeliTextPrimary,
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        Button(
            onClick = onSignInWithGoogle,
            enabled = !isLoading,
            colors = ButtonDefaults.buttonColors(
                containerColor = Color.White,
                disabledContainerColor = Color.White.copy(alpha = 0.7f)
            ),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
                .testTag("google_signin_button")
        ) {
            if (isLoading) {
                CircularProgressIndicator(
                    color = NeliMagenta,
                    strokeWidth = 2.5.dp,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = "Signing in with Google...",
                    color = Color.Black,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(24.dp)
                        .clip(CircleShape)
                        .background(NeliLogoGradientBrush),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "G",
                        color = Color.White,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Black
                    )
                }
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = "Continue with Google",
                    color = Color.Black,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.ExtraBold
                )
            }
        }
    }
}

@Composable
private fun SignedInMovieProfileCard(
    user: UserAccountEntity,
    loyaltyTier: String,
    loyaltyPoints: Int,
    isPremiumActive: Boolean,
    usernameUpdateMessage: String?,
    onEditNameClick: () -> Unit
) {
    val initials = remember(user.realName, user.email) {
        val source = user.realName.ifBlank { user.email }.trim()
        source.split(" ")
            .filter { it.isNotBlank() }
            .take(2)
            .joinToString("") { it.first().uppercase() }
            .ifBlank { "NP" }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(
                Brush.linearGradient(
                    colors = listOf(NeliSurface, NeliSurfaceVariant)
                )
            )
            .border(1.dp, NeliBorder, RoundedCornerShape(24.dp))
            .padding(18.dp)
            .testTag("movie_account_profile_card"),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(66.dp)
                    .clip(CircleShape)
                    .background(NeliLogoGradientBrush)
                    .padding(3.dp),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(CircleShape)
                        .background(NeliBackground),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = initials,
                        color = NeliTextPrimary,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Black
                    )
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = user.realName.ifBlank { "Neliplay Member" },
                        color = NeliTextPrimary,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Black,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Icon(
                        imageVector = Icons.Default.CheckCircle,
                        contentDescription = "Verified Google account",
                        tint = NeliGenreCyan,
                        modifier = Modifier.size(16.dp)
                    )
                }
                Text(
                    text = user.email.ifBlank { "Signed in with Google" },
                    color = NeliTextSecondary,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Row(
                    modifier = Modifier.padding(top = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(
                                if (isPremiumActive) NeliGold.copy(alpha = 0.2f)
                                else NeliMagenta.copy(alpha = 0.16f)
                            )
                            .padding(horizontal = 9.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Star,
                            contentDescription = null,
                            tint = if (isPremiumActive) NeliGold else NeliMagenta,
                            modifier = Modifier.size(12.dp)
                        )
                        Text(
                            text = loyaltyTier,
                            color = if (isPremiumActive) NeliGold else NeliMagenta,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                    Text(
                        text = "$loyaltyPoints pts",
                        color = NeliTextSecondary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            IconButton(
                onClick = onEditNameClick,
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(NeliSurfaceVariant)
                    .border(1.dp, NeliBorder, CircleShape)
                    .testTag("edit_profile_name_button")
            ) {
                Icon(
                    imageVector = Icons.Default.Edit,
                    contentDescription = "Edit Name",
                    tint = NeliTextPrimary,
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        if (!usernameUpdateMessage.isNullOrBlank()) {
            Text(
                text = usernameUpdateMessage,
                color = NeliGenreCyan,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
private fun MovieAccountStatTile(
    icon: ImageVector,
    label: String,
    count: Int,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    testTag: String
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .background(NeliSurface)
            .border(1.dp, NeliBorder, RoundedCornerShape(18.dp))
            .tvGeminiFocusable(shape = RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 14.dp, horizontal = 10.dp)
            .testTag(testTag),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = accent,
            modifier = Modifier.size(20.dp)
        )
        Text(
            text = count.toString(),
            color = NeliTextPrimary,
            fontSize = 19.sp,
            fontWeight = FontWeight.Black
        )
        Text(
            text = label,
            color = NeliTextSecondary,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1
        )
    }
}

@Composable
private fun AccountContinueMiniCard(
    entry: ContinueWatchingEntry,
    onClick: () -> Unit
) {
    val context = LocalContext.current
    Column(
        modifier = Modifier
            .width(146.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(NeliSurface)
            .border(1.dp, NeliBorder, RoundedCornerShape(14.dp))
            .tvGeminiFocusable(shape = RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(82.dp)
                .background(NeliSurfaceVariant)
        ) {
            AsyncImage(
                model = ImageRequest.Builder(context)
                    .data(entry.posterUrl)
                    .crossfade(true)
                    .diskCachePolicy(CachePolicy.ENABLED)
                    .build(),
                contentDescription = entry.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.25f)),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(NeliLogoButtonBrush),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.PlayArrow,
                        contentDescription = "Resume",
                        tint = Color.White,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
        LinearProgressIndicator(
            progress = { (entry.progressPercent / 100f).coerceIn(0.04f, 1f) },
            modifier = Modifier
                .fillMaxWidth()
                .height(3.dp),
            color = NeliMagenta,
            trackColor = NeliSurfaceVariant
        )
        Text(
            text = entry.title,
            color = NeliTextPrimary,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 7.dp)
        )
    }
}

@Composable
private fun MovieSettingsGroupCard(
    title: String,
    content: @Composable () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = title,
            color = NeliTextSecondary,
            fontSize = 12.sp,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = 0.4.sp,
            modifier = Modifier.padding(start = 4.dp)
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(NeliSurface)
                .border(1.dp, NeliBorder, RoundedCornerShape(20.dp))
        ) {
            content()
        }
    }
}

@Composable
private fun MovieSettingsSwitchRow(
    icon: ImageVector,
    iconTint: Color,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = title,
            tint = iconTint,
            modifier = Modifier.size(20.dp)
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = title,
                color = NeliTextPrimary,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = subtitle,
                color = NeliTextSecondary,
                fontSize = 11.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = NeliMagenta,
                uncheckedThumbColor = NeliTextSecondary,
                uncheckedTrackColor = NeliSurfaceVariant
            )
        )
    }
}

@Composable
private fun MovieSettingsActionRow(
    icon: ImageVector,
    iconTint: Color,
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = title,
            tint = iconTint,
            modifier = Modifier.size(20.dp)
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = title,
                color = NeliTextPrimary,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = subtitle,
                color = NeliTextSecondary,
                fontSize = 11.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        Icon(
            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = NeliTextSecondary,
            modifier = Modifier.size(20.dp)
        )
    }
}
