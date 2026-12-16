package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockReset
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.CachePolicy
import coil.request.ImageRequest
import com.example.data.ContinueWatchingEntry
import com.example.data.NeliAppUpdateManager
import com.example.data.NeliWatchProgressManager
import com.example.data.local.FirebaseConfigEntity
import com.example.data.local.UserAccountEntity
import com.example.data.local.WatchlistItemEntity
import com.example.security.NeliBiometricAuthManager
import com.example.security.NeliMidnightSecurityManager
import com.example.ui.theme.NeliBackground
import com.example.ui.theme.NeliLogoButtonBrush
import com.example.ui.theme.NeliLogoGradientBrush
import com.example.ui.theme.NeliMagenta
import com.example.ui.theme.NeliNeonCyan
import com.example.ui.theme.NeliSurface
import com.example.ui.theme.NeliTextPrimary
import com.example.ui.theme.NeliTextSecondary
import com.example.ui.theme.NeliThemeManager
import kotlinx.coroutines.launch

/**
 * MovieBox-Style "Me" Account & Clean Settings Screen in NeliPlay's Signature OLED & Magenta/Cyan Palette:
 * - Preserves strictly real NeliPlay features (Google Sign-In, Edit Name, My List, Downloads,
 *   Watch History with horizontal thumbnails + Clear All, Settings sub-screen, and neliplay.ai.studio).
 * - Omits unimplemented features (Hot Novels, Rewards Center, Community/Posts, Admin Catalog/Domain controls).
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
    val accountPrefs by NeliWatchProgressManager.preferences.collectAsState()
    val releaseInfo by NeliAppUpdateManager.releaseInfo.collectAsState()
    val watchedMovies = remember(continueAll) { continueAll.filter { !it.isLiveBroadcast } }

    var activeInfoPage by rememberSaveable { mutableStateOf<AccountInfoPageType?>(null) }
    var isSettingsOpen by rememberSaveable { mutableStateOf(false) }
    var showEditNameDialog by rememberSaveable { mutableStateOf(false) }
    var editNameDraft by rememberSaveable(currentUser?.uid, showEditNameDialog) {
        mutableStateOf(currentUser?.realName.orEmpty())
    }
    var isCheckingUpdate by remember { mutableStateOf(false) }
    var selectedQualityMode by remember(firebaseConfig.networkMode) {
        mutableStateOf(firebaseConfig.networkMode.ifBlank { "AUTO_ADAPTIVE" })
    }

    val cutoutTop = WindowInsets.displayCutout.asPaddingValues().calculateTopPadding()
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val safeTop = if (isTvDevice) 8.dp else maxOf(cutoutTop, statusTop, 22.dp) + 6.dp

    // 1. Legal / About / Help Info Sub-Page
    val openInfo = activeInfoPage
    if (openInfo != null) {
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

    // 2. MovieBox-Style Clean Settings Sub-Screen (Screenshot 13)
    if (isSettingsOpen) {
        BackHandler { isSettingsOpen = false }
        MovieBoxSettingsSubScreen(
            topPadding = safeTop,
            isSignedIn = currentUser != null,
            notificationsEnabled = accountPrefs.dailyMovieNotificationsEnabled,
            selectedQualityMode = selectedQualityMode,
            familyModeEnabled = NeliThemeManager.isFamilyModeEnabled,
            autoMiniplayerEnabled = NeliThemeManager.isPipModeAllowed,
            isLightTheme = NeliThemeManager.isLightMode,
            hasNewVersion = releaseInfo.isNewUpdateAvailable,
            isCheckingUpdate = isCheckingUpdate,
            onBack = { isSettingsOpen = false },
            onToggleNotifications = { enabled ->
                NeliWatchProgressManager.setNotificationToggles(
                    context = context,
                    dailyMovies = enabled,
                    liveSports = enabled,
                    soundEnabled = accountPrefs.notificationSoundEnabled
                )
            },
            onCycleQualityMode = {
                val nextMode = when (selectedQualityMode) {
                    "AUTO_ADAPTIVE" -> "HIGH_QUALITY"
                    "HIGH_QUALITY" -> "DATA_SAVER"
                    else -> "AUTO_ADAPTIVE"
                }
                selectedQualityMode = nextMode
                onUpdateNetworkPreferences(nextMode, firebaseConfig.allowMobileData)
            },
            onToggleFamilyMode = { enabled ->
                NeliThemeManager.setFamilyModeEnabled(context, enabled)
            },
            onToggleAutoMiniplayer = { enabled ->
                NeliThemeManager.setPipModeAllowed(context, enabled)
            },
            onToggleLightTheme = { enabled ->
                NeliThemeManager.setThemeMode(context, enabled)
            },
            onCheckUpdate = {
                if (releaseInfo.isNewUpdateAvailable) {
                    NeliAppUpdateManager.openInAppUpdatePopupFromHeader()
                } else {
                    isCheckingUpdate = true
                    coroutineScope.launch {
                        runCatching {
                            NeliAppUpdateManager.checkForUpdates(context, triggeredByUser = true)
                        }
                        isCheckingUpdate = false
                        if (NeliAppUpdateManager.releaseInfo.value.isNewUpdateAvailable) {
                            NeliAppUpdateManager.openInAppUpdatePopupFromHeader()
                        }
                    }
                }
            },
            onOpenInfoPage = { page -> activeInfoPage = page },
            onSignOut = {
                isSettingsOpen = false
                onSignOut()
            },
            modifier = modifier
        )
        return
    }

    // 3. Edit Display Name Dialog
    if (showEditNameDialog && currentUser != null) {
        val dialogFocus = LocalFocusManager.current
        val dialogKb = LocalSoftwareKeyboardController.current
        val closeEditName = {
            dialogFocus.clearFocus(force = true)
            dialogKb?.hide()
            showEditNameDialog = false
        }
        AlertDialog(
            onDismissRequest = closeEditName,
            containerColor = NeliSurface,
            titleContentColor = NeliTextPrimary,
            textContentColor = NeliTextSecondary,
            title = { Text("Edit Profile Name", fontWeight = FontWeight.ExtraBold) },
            text = {
                OutlinedTextField(
                    value = editNameDraft,
                    onValueChange = { editNameDraft = it },
                    label = { Text("Display Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val trimmed = editNameDraft.trim()
                        if (trimmed.isNotBlank()) onUpdateUsername(trimmed)
                        closeEditName()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = NeliMagenta)
                ) { Text("Save", fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = closeEditName) { Text("Cancel") }
            }
        )
    }

    // 4. Main MovieBox-Style "Me" Screen (Screenshot 14)
    val cardBg = if (NeliThemeManager.isLightMode) Color(0xFFFFFFFF) else Color(0xFF14141A)
    val dividerColor = Color.White.copy(alpha = if (NeliThemeManager.isLightMode) 0.0f else 0.06f)

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(NeliBackground)
            .testTag("neli_account_screen"),
        contentPadding = PaddingValues(top = safeTop, start = 14.dp, end = 14.dp, bottom = 36.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // ── Profile / Google Login Header ──
        item(key = "me_profile_header") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                if (currentUser == null) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "Log in to your account",
                            color = NeliTextPrimary,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Text(
                            text = "Sync your watchlist & history with Google",
                            color = NeliTextSecondary,
                            fontSize = 12.5.sp
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(NeliLogoButtonBrush)
                            .clickable(enabled = !isAuthLoading, onClick = onSignInWithGoogle)
                            .padding(horizontal = 18.dp, vertical = 10.dp)
                            .testTag("account_google_sign_in_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        if (isAuthLoading) {
                            CircularProgressIndicator(
                                color = Color.White,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(18.dp)
                            )
                        } else {
                            Text(
                                text = "Log in",
                                color = Color.White,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(50.dp)
                                .clip(CircleShape)
                                .background(Color(0xFF1D1D25))
                                .border(2.dp, NeliLogoGradientBrush, CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = currentUser.realName.ifBlank { currentUser.email }.take(1).uppercase(),
                                color = Color.White,
                                fontSize = 20.sp,
                                fontWeight = FontWeight.Black
                            )
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = currentUser.realName.ifBlank { "NeliPlay Member" },
                                color = NeliTextPrimary,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.ExtraBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = currentUser.email,
                                color = NeliTextSecondary,
                                fontSize = 12.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    IconButton(
                        onClick = { showEditNameDialog = true },
                        modifier = Modifier.size(38.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Edit,
                            contentDescription = "Edit Name",
                            tint = NeliTextSecondary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }

        // Auth Error / Username Message Banner
        if (!authError.isNullOrBlank()) {
            item(key = "me_auth_error") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0x33FF1744))
                        .border(0.8.dp, Color(0xFFFF1744), RoundedCornerShape(10.dp))
                        .clickable(onClick = onClearAuthError)
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = authError,
                        color = Color.White,
                        fontSize = 12.5.sp,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        if (!usernameUpdateMessage.isNullOrBlank()) {
            item(key = "me_username_msg") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(NeliNeonCyan.copy(alpha = 0.14f))
                        .clickable(onClick = onClearUsernameUpdateMessage)
                        .padding(12.dp)
                ) {
                    Text(text = usernameUpdateMessage, color = NeliNeonCyan, fontSize = 12.5.sp)
                }
            }
        }

        // ── Main Library Group Card: My List + Downloads + Watch History (with horizontal thumbnails) ──
        item(key = "me_library_group_card") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(cardBg)
                    .border(0.6.dp, Color.White.copy(alpha = 0.06f), RoundedCornerShape(14.dp))
            ) {
                MovieBoxMeListRow(
                    icon = Icons.Default.BookmarkBorder,
                    title = "My List",
                    trailingText = "${watchlist.size}",
                    onClick = { onOpenLibrarySection(LibrarySectionTab.MY_LIST) },
                    testTag = "me_row_my_list"
                )
                HorizontalDivider(color = dividerColor, modifier = Modifier.padding(horizontal = 14.dp))

                MovieBoxMeListRow(
                    icon = Icons.Default.Download,
                    title = "Downloads",
                    trailingText = "$downloadsCount",
                    onClick = { onOpenLibrarySection(LibrarySectionTab.DOWNLOADS) },
                    testTag = "me_row_downloads"
                )
                HorizontalDivider(color = dividerColor, modifier = Modifier.padding(horizontal = 14.dp))

                // Watch History Row + Clear All + Horizontal Thumbnail Strip (Screenshot 14)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = if (watchedMovies.isNotEmpty()) 14.dp else 0.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onOpenLibrarySection(LibrarySectionTab.WATCHED) }
                            .padding(horizontal = 14.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.History,
                                contentDescription = null,
                                tint = NeliTextPrimary,
                                modifier = Modifier.size(21.dp)
                            )
                            Text(
                                text = "Watch History",
                                color = NeliTextPrimary,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (watchedMovies.isNotEmpty()) {
                                Row(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable { NeliWatchProgressManager.clearAllWatchHistory(context) }
                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                        .testTag("clear_watch_history_button"),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.DeleteOutline,
                                        contentDescription = "Clear Watch History",
                                        tint = NeliTextSecondary,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Text("Clear", color = NeliTextSecondary, fontSize = 12.sp)
                                }
                            }
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                contentDescription = null,
                                tint = NeliTextSecondary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }

                    if (watchedMovies.isNotEmpty()) {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 14.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            items(watchedMovies.take(12), key = { "me_hist_${it.id}" }) { entry ->
                                Column(
                                    modifier = Modifier
                                        .width(126.dp)
                                        .clickable { onResumeContinueWatching(entry) },
                                    verticalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .aspectRatio(16f / 10f)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(Color(0xFF1E1E26))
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
                                                .align(Alignment.Center)
                                                .size(28.dp)
                                                .clip(CircleShape)
                                                .background(Color.Black.copy(alpha = 0.6f)),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.PlayArrow,
                                                contentDescription = "Resume",
                                                tint = Color.White,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                        LinearProgressIndicator(
                                            progress = { (entry.progressPercent / 100f).coerceIn(0.05f, 1f) },
                                            color = NeliMagenta,
                                            trackColor = Color.White.copy(alpha = 0.25f),
                                            modifier = Modifier
                                                .align(Alignment.BottomCenter)
                                                .fillMaxWidth()
                                                .height(2.5.dp)
                                        )
                                    }
                                    Text(
                                        text = entry.title,
                                        color = NeliTextPrimary,
                                        fontSize = 12.sp,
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

        // ── Settings & NeliPlay Website Card ──
        item(key = "me_settings_and_web_card") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(cardBg)
                    .border(0.6.dp, Color.White.copy(alpha = 0.06f), RoundedCornerShape(14.dp))
            ) {
                MovieBoxMeListRow(
                    icon = Icons.Default.Settings,
                    title = "Settings",
                    trailingText = if (releaseInfo.isNewUpdateAvailable) "New Version" else "",
                    trailingHighlight = releaseInfo.isNewUpdateAvailable,
                    onClick = { isSettingsOpen = true },
                    testTag = "me_row_settings"
                )
                HorizontalDivider(color = dividerColor, modifier = Modifier.padding(horizontal = 14.dp))

                MovieBoxMeListRow(
                    icon = Icons.Default.Language,
                    title = "Open NeliPlay Website",
                    trailingText = "neliplay.ai.studio",
                    onClick = {
                        runCatching {
                            context.startActivity(
                                Intent(Intent.ACTION_VIEW, Uri.parse("https://neliplay.ai.studio"))
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            )
                        }
                    },
                    testTag = "me_row_website"
                )
            }
        }

        // ── Midnight 18+ Security & Birthday Password Reset Card (Bottom of Me Page) ──
        if (!NeliThemeManager.isFamilyModeEnabled) {
            item(key = "me_midnight_password_reset_card") {
                MidnightSecurityMeCard(cardBg = cardBg, dividerColor = dividerColor)
            }
        }
    }
}

@Composable
private fun MovieBoxMeListRow(
    icon: ImageVector,
    title: String,
    trailingText: String = "",
    trailingHighlight: Boolean = false,
    onClick: () -> Unit,
    testTag: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 15.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.weight(1f)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = NeliTextPrimary,
                modifier = Modifier.size(21.dp)
            )
            Text(
                text = title,
                color = NeliTextPrimary,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (trailingText.isNotBlank()) {
                Text(
                    text = trailingText,
                    color = if (trailingHighlight) NeliMagenta else NeliTextSecondary,
                    fontSize = 13.sp,
                    fontWeight = if (trailingHighlight) FontWeight.Bold else FontWeight.Normal
                )
            }
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = NeliTextSecondary,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
private fun MovieBoxSettingsSubScreen(
    topPadding: androidx.compose.ui.unit.Dp,
    isSignedIn: Boolean,
    notificationsEnabled: Boolean,
    selectedQualityMode: String,
    familyModeEnabled: Boolean,
    autoMiniplayerEnabled: Boolean,
    isLightTheme: Boolean,
    hasNewVersion: Boolean,
    isCheckingUpdate: Boolean,
    onBack: () -> Unit,
    onToggleNotifications: (Boolean) -> Unit,
    onCycleQualityMode: () -> Unit,
    onToggleFamilyMode: (Boolean) -> Unit,
    onToggleAutoMiniplayer: (Boolean) -> Unit,
    onToggleLightTheme: (Boolean) -> Unit,
    onCheckUpdate: () -> Unit,
    onOpenInfoPage: (AccountInfoPageType) -> Unit,
    onSignOut: () -> Unit,
    modifier: Modifier = Modifier
) {
    val cardBg = if (isLightTheme) Color(0xFFFFFFFF) else Color(0xFF14141A)
    val dividerColor = Color.White.copy(alpha = if (isLightTheme) 0.0f else 0.06f)

    val qualityLabel = when (selectedQualityMode) {
        "HIGH_QUALITY" -> "High Quality"
        "DATA_SAVER" -> "Data Saver"
        else -> "Auto"
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(NeliBackground)
            .testTag("moviebox_settings_screen")
    ) {
        // Header: < Back + centered Settings
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = topPadding, bottom = 10.dp, start = 8.dp, end = 14.dp)
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .size(42.dp)
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back",
                    tint = NeliTextPrimary
                )
            }
            Text(
                text = "Settings",
                color = NeliTextPrimary,
                fontSize = 18.sp,
                fontWeight = FontWeight.ExtraBold,
                modifier = Modifier.align(Alignment.Center)
            )
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Section 1: Your app and preferences
            item(key = "settings_prefs_section") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Your app and preferences",
                        color = NeliTextSecondary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.padding(start = 4.dp)
                    )
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(cardBg)
                            .border(0.6.dp, Color.White.copy(alpha = 0.06f), RoundedCornerShape(14.dp))
                    ) {
                        MovieBoxSettingsSwitchRow(
                            title = "Notifications",
                            subtitle = "Movie alerts & new episode updates",
                            checked = notificationsEnabled,
                            onCheckedChange = onToggleNotifications
                        )
                        HorizontalDivider(color = dividerColor, modifier = Modifier.padding(horizontal = 14.dp))

                        MovieBoxSettingsActionRow(
                            title = "Playback Quality",
                            trailingText = qualityLabel,
                            onClick = onCycleQualityMode
                        )
                        HorizontalDivider(color = dividerColor, modifier = Modifier.padding(horizontal = 14.dp))

                        MovieBoxSettingsSwitchRow(
                            title = "Family Mode",
                            subtitle = "Helps hide potentially mature 18+ videos. No filter is 100% accurate.",
                            checked = familyModeEnabled,
                            onCheckedChange = onToggleFamilyMode
                        )
                        HorizontalDivider(color = dividerColor, modifier = Modifier.padding(horizontal = 14.dp))

                        MovieBoxSettingsSwitchRow(
                            title = "Auto activate Miniplayer",
                            subtitle = "Automatically enables Picture-in-Picture when switching away during playback.",
                            checked = autoMiniplayerEnabled,
                            onCheckedChange = onToggleAutoMiniplayer
                        )
                        HorizontalDivider(color = dividerColor, modifier = Modifier.padding(horizontal = 14.dp))

                        MovieBoxSettingsSwitchRow(
                            title = "Light Mode",
                            subtitle = "Switch between OLED Dark Cinema and Light theme",
                            checked = isLightTheme,
                            onCheckedChange = onToggleLightTheme
                        )
                    }
                }
            }

            // Section 2: More info and support
            item(key = "settings_support_section") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "More info and support",
                        color = NeliTextSecondary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.padding(start = 4.dp)
                    )
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(cardBg)
                            .border(0.6.dp, Color.White.copy(alpha = 0.06f), RoundedCornerShape(14.dp))
                    ) {
                        MovieBoxSettingsActionRow(
                            title = "Check update",
                            trailingText = when {
                                isCheckingUpdate -> "Checking..."
                                hasNewVersion -> "New Version"
                                else -> "Up to date"
                            },
                            trailingHighlight = hasNewVersion,
                            onClick = onCheckUpdate
                        )
                        HorizontalDivider(color = dividerColor, modifier = Modifier.padding(horizontal = 14.dp))

                        MovieBoxSettingsActionRow(
                            title = "About NeliPlay",
                            onClick = { onOpenInfoPage(AccountInfoPageType.ABOUT_NELIPLAY) }
                        )
                        HorizontalDivider(color = dividerColor, modifier = Modifier.padding(horizontal = 14.dp))

                        MovieBoxSettingsActionRow(
                            title = "About Baynith Alex",
                            onClick = { onOpenInfoPage(AccountInfoPageType.ABOUT_BAYNITH_ALEX) }
                        )
                        HorizontalDivider(color = dividerColor, modifier = Modifier.padding(horizontal = 14.dp))

                        MovieBoxSettingsActionRow(
                            title = "About Nelson Betram",
                            onClick = { onOpenInfoPage(AccountInfoPageType.ABOUT_NELSON_BETRAM) }
                        )
                        HorizontalDivider(color = dividerColor, modifier = Modifier.padding(horizontal = 14.dp))

                        MovieBoxSettingsActionRow(
                            title = "Privacy Policy",
                            onClick = { onOpenInfoPage(AccountInfoPageType.PRIVACY_TERMS) }
                        )
                        HorizontalDivider(color = dividerColor, modifier = Modifier.padding(horizontal = 14.dp))

                        MovieBoxSettingsActionRow(
                            title = "Help & FAQ",
                            onClick = { onOpenInfoPage(AccountInfoPageType.HELP_FAQ) }
                        )

                        if (isSignedIn) {
                            HorizontalDivider(color = dividerColor, modifier = Modifier.padding(horizontal = 14.dp))
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable(onClick = onSignOut)
                                    .padding(horizontal = 14.dp, vertical = 15.dp)
                                    .testTag("settings_logout_row"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.Logout,
                                        contentDescription = null,
                                        tint = NeliMagenta,
                                        modifier = Modifier.size(19.dp)
                                    )
                                    Text(
                                        text = "Log out",
                                        color = NeliTextPrimary,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                    contentDescription = null,
                                    tint = NeliTextSecondary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MovieBoxSettingsActionRow(
    title: String,
    trailingText: String = "",
    trailingHighlight: Boolean = false,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 15.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = title,
            color = NeliTextPrimary,
            fontSize = 15.sp,
            fontWeight = FontWeight.Medium
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (trailingText.isNotBlank()) {
                Text(
                    text = trailingText,
                    color = if (trailingHighlight) NeliNeonCyan else NeliTextSecondary,
                    fontSize = 13.sp,
                    fontWeight = if (trailingHighlight) FontWeight.Bold else FontWeight.Normal
                )
            }
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = NeliTextSecondary,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
private fun MovieBoxSettingsSwitchRow(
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
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(end = 12.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Text(
                text = title,
                color = NeliTextPrimary,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium
            )
            if (subtitle.isNotBlank()) {
                Text(
                    text = subtitle,
                    color = NeliTextSecondary,
                    fontSize = 12.sp,
                    lineHeight = 16.sp
                )
            }
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = NeliMagenta,
                uncheckedThumbColor = Color.White,
                uncheckedTrackColor = Color(0xFF3A3A44)
            )
        )
    }
}

@Composable
private fun MidnightSecurityMeCard(
    cardBg: Color,
    dividerColor: Color
) {
    val context = LocalContext.current
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    var isDeviceSecure by remember { mutableStateOf(NeliBiometricAuthManager.isDeviceSecure(context)) }
    var hasCustomPin by remember { mutableStateOf(NeliMidnightSecurityManager.hasCustomPinConfigured(context)) }
    var isAgeVerified by remember { mutableStateOf(NeliMidnightSecurityManager.isAgeVerified(context)) }
    var selectedTimeoutMs by remember { mutableStateOf(NeliMidnightSecurityManager.getSessionTimeoutMs(context)) }
    var statusBanner by remember { mutableStateOf<String?>(null) }

    var showChangePinDialog by rememberSaveable { mutableStateOf(false) }
    var showBirthdayResetDialog by rememberSaveable { mutableStateOf(false) }
    var showReRegisterConfirm by rememberSaveable { mutableStateOf(false) }

    androidx.compose.runtime.DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                isDeviceSecure = NeliBiometricAuthManager.isDeviceSecure(context)
                hasCustomPin = NeliMidnightSecurityManager.hasCustomPinConfigured(context)
                isAgeVerified = NeliMidnightSecurityManager.isAgeVerified(context)
                selectedTimeoutMs = NeliMidnightSecurityManager.getSessionTimeoutMs(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    if (showChangePinDialog) {
        val dialogFocus = LocalFocusManager.current
        val dialogKb = LocalSoftwareKeyboardController.current
        val closeChangePin = {
            dialogFocus.clearFocus(force = true)
            dialogKb?.hide()
            showChangePinDialog = false
        }
        var currentPin by remember { mutableStateOf("") }
        var newPin by remember { mutableStateOf("") }
        var confirmPin by remember { mutableStateOf("") }
        var errorMsg by remember { mutableStateOf<String?>(null) }

        AlertDialog(
            onDismissRequest = closeChangePin,
            containerColor = NeliSurface,
            titleContentColor = NeliTextPrimary,
            textContentColor = NeliTextSecondary,
            title = { Text("Change Midnight PIN", fontWeight = FontWeight.ExtraBold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = currentPin,
                        onValueChange = { currentPin = it; errorMsg = null },
                        label = { Text("Current PIN / Password") },
                        singleLine = true,
                        visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth().testTag("me_change_pin_current")
                    )
                    OutlinedTextField(
                        value = newPin,
                        onValueChange = { newPin = it; errorMsg = null },
                        label = { Text("New PIN (min 4 characters)") },
                        singleLine = true,
                        visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth().testTag("me_change_pin_new")
                    )
                    OutlinedTextField(
                        value = confirmPin,
                        onValueChange = { confirmPin = it; errorMsg = null },
                        label = { Text("Confirm New PIN") },
                        singleLine = true,
                        visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth().testTag("me_change_pin_confirm")
                    )
                    if (!errorMsg.isNullOrBlank()) {
                        Text(errorMsg!!, color = Color(0xFFFF6B8B), fontSize = 12.sp)
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (newPin.trim() != confirmPin.trim()) {
                            errorMsg = "New PIN confirmation does not match."
                            return@Button
                        }
                        val res = NeliMidnightSecurityManager.changeCustomPin(context, currentPin, newPin)
                        if (res.success) {
                            hasCustomPin = true
                            statusBanner = res.message
                            closeChangePin()
                        } else {
                            errorMsg = res.message
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = NeliMagenta)
                ) { Text("Update PIN", fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = closeChangePin) { Text("Cancel") }
            }
        )
    }

    if (showBirthdayResetDialog) {
        val dialogFocus = LocalFocusManager.current
        val dialogKb = LocalSoftwareKeyboardController.current
        val closeBirthdayReset = {
            dialogFocus.clearFocus(force = true)
            dialogKb?.hide()
            showBirthdayResetDialog = false
        }
        var dobInput by remember { mutableStateOf("") }
        var newPin by remember { mutableStateOf("") }
        var confirmPin by remember { mutableStateOf("") }
        var errorMsg by remember { mutableStateOf<String?>(null) }

        AlertDialog(
            onDismissRequest = closeBirthdayReset,
            containerColor = NeliSurface,
            titleContentColor = NeliTextPrimary,
            textContentColor = NeliTextSecondary,
            title = { Text("Reset Midnight Password", fontWeight = FontWeight.ExtraBold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Enter your registered Birthday Date (YYYY-MM-DD, 18+) to reset your Midnight PIN/password.",
                        fontSize = 12.5.sp,
                        color = NeliTextSecondary
                    )
                    OutlinedTextField(
                        value = dobInput,
                        onValueChange = { dobInput = it; errorMsg = null },
                        label = { Text("Birthday Date (YYYY-MM-DD)") },
                        placeholder = { Text("e.g. 1998-06-15") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("me_reset_pin_dob")
                    )
                    OutlinedTextField(
                        value = newPin,
                        onValueChange = { newPin = it; errorMsg = null },
                        label = { Text("New Midnight PIN (min 4 chars)") },
                        singleLine = true,
                        visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth().testTag("me_reset_pin_new")
                    )
                    OutlinedTextField(
                        value = confirmPin,
                        onValueChange = { confirmPin = it; errorMsg = null },
                        label = { Text("Confirm New PIN") },
                        singleLine = true,
                        visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth().testTag("me_reset_pin_confirm")
                    )
                    if (!errorMsg.isNullOrBlank()) {
                        Text(errorMsg!!, color = Color(0xFFFF6B8B), fontSize = 12.sp)
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (newPin.trim() != confirmPin.trim()) {
                            errorMsg = "New PIN confirmation does not match."
                            return@Button
                        }
                        val res = NeliMidnightSecurityManager.resetCustomPinWithBirthday(
                            context = context,
                            dobIso = dobInput,
                            newPin = newPin
                        )
                        if (res.success) {
                            hasCustomPin = true
                            isAgeVerified = true
                            statusBanner = res.message
                            closeBirthdayReset()
                        } else {
                            errorMsg = res.message
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = NeliMagenta),
                    modifier = Modifier.testTag("me_reset_pin_submit")
                ) { Text("Reset Password", fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = closeBirthdayReset) { Text("Cancel") }
            }
        )
    }

    if (showReRegisterConfirm) {
        AlertDialog(
            onDismissRequest = { showReRegisterConfirm = false },
            containerColor = NeliSurface,
            titleContentColor = NeliTextPrimary,
            textContentColor = NeliTextSecondary,
            title = { Text("Re-register Midnight Access?", fontWeight = FontWeight.ExtraBold) },
            text = {
                Text(
                    "This clears your local Midnight age & PIN setup so you can verify your birthday and create a new password the next time you open Midnight."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        NeliMidnightSecurityManager.resetCustomMidnightPinByReRegistration(context)
                        hasCustomPin = false
                        isAgeVerified = false
                        statusBanner = "Midnight local PIN cleared. Re-verify age when opening Midnight."
                        showReRegisterConfirm = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = NeliMagenta)
                ) { Text("Clear & Re-register") }
            },
            dismissButton = {
                TextButton(onClick = { showReRegisterConfirm = false }) { Text("Cancel") }
            }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(cardBg)
            .border(0.6.dp, Color.White.copy(alpha = 0.06f), RoundedCornerShape(14.dp))
            .testTag("me_midnight_security_card")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.weight(1f)
            ) {
                Icon(
                    imageVector = Icons.Default.Lock,
                    contentDescription = "Midnight Security",
                    tint = NeliMagenta,
                    modifier = Modifier.size(20.dp)
                )
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "Midnight 18+ Security",
                        color = NeliTextPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = if (isDeviceSecure) {
                            "Protected by Android Screen Lock (Biometric / PIN / Pattern)"
                        } else {
                            "Device lock off • Age (${if (isAgeVerified) "18+ verified" else "not set"}) & Custom PIN"
                        },
                        color = NeliTextSecondary,
                        fontSize = 12.sp
                    )
                }
            }
        }

        if (!statusBanner.isNullOrBlank()) {
            Text(
                text = statusBanner!!,
                color = NeliNeonCyan,
                fontSize = 12.sp,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp)
            )
        }

        HorizontalDivider(color = dividerColor, modifier = Modifier.padding(horizontal = 14.dp))

        // Auto-lock inactivity timeout options
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "Midnight Auto-Lock Timeout",
                color = NeliTextPrimary,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.SemiBold
            )
            val timeoutOptions = listOf(
                NeliMidnightSecurityManager.TIMEOUT_ON_BACKGROUND to "Immediate",
                NeliMidnightSecurityManager.TIMEOUT_2_MINUTES to "2 min",
                NeliMidnightSecurityManager.TIMEOUT_5_MINUTES to "5 min",
                NeliMidnightSecurityManager.TIMEOUT_15_MINUTES to "15 min"
            )
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(timeoutOptions) { (ms, label) ->
                    val selected = selectedTimeoutMs == ms
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(
                                if (selected) NeliMagenta.copy(alpha = 0.22f)
                                else Color.White.copy(alpha = 0.06f)
                            )
                            .border(
                                1.dp,
                                if (selected) NeliMagenta else Color.White.copy(alpha = 0.14f),
                                RoundedCornerShape(999.dp)
                            )
                            .clickable {
                                selectedTimeoutMs = ms
                                NeliMidnightSecurityManager.setSessionTimeoutMs(context, ms)
                            }
                            .padding(horizontal = 12.dp, vertical = 7.dp)
                    ) {
                        Text(
                            text = label,
                            color = if (selected) NeliMagenta else NeliTextSecondary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }

        if (!isDeviceSecure) {
            if (hasCustomPin) {
                HorizontalDivider(color = dividerColor, modifier = Modifier.padding(horizontal = 14.dp))
                MovieBoxMeListRow(
                    icon = Icons.Default.Lock,
                    title = "Change Midnight PIN",
                    trailingText = "Configured",
                    onClick = { showChangePinDialog = true },
                    testTag = "me_row_change_midnight_pin"
                )
            }
            HorizontalDivider(color = dividerColor, modifier = Modifier.padding(horizontal = 14.dp))
            MovieBoxMeListRow(
                icon = Icons.Default.LockReset,
                title = "Reset Midnight Password (Birthday)",
                trailingText = if (hasCustomPin) "Verify DOB" else "Set up",
                trailingHighlight = true,
                onClick = { showBirthdayResetDialog = true },
                testTag = "me_row_reset_midnight_birthday"
            )
            if (hasCustomPin || isAgeVerified) {
                HorizontalDivider(color = dividerColor, modifier = Modifier.padding(horizontal = 14.dp))
                MovieBoxMeListRow(
                    icon = Icons.Default.DeleteOutline,
                    title = "Clear Local Midnight Registration",
                    onClick = { showReRegisterConfirm = true },
                    testTag = "me_row_clear_midnight_pin"
                )
            }
        }
    }
}

