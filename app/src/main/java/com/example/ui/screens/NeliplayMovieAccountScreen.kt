package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FamilyRestroom
import androidx.compose.material.icons.filled.HighQuality
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockReset
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Policy
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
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
import com.example.ui.theme.NeliBlackBlueBorder
import com.example.ui.theme.NeliBlackBlueElevated
import com.example.ui.theme.NeliBlackBlueGlow
import com.example.ui.theme.NeliBlackBlueSurface
import com.example.ui.theme.NeliBorder
import com.example.ui.theme.NeliLogoButtonBrush
import com.example.ui.theme.NeliLogoGradientBrush
import com.example.ui.theme.NeliMagenta
import com.example.ui.theme.NeliMainBackgroundBrush
import com.example.ui.theme.NeliOrangeLight
import com.example.ui.theme.NeliPink
import com.example.ui.theme.NeliSunsetCoral
import com.example.ui.theme.NeliSurface
import com.example.ui.theme.NeliSurfaceVariant
import com.example.ui.theme.NeliTextMuted
import com.example.ui.theme.NeliTextPrimary
import com.example.ui.theme.NeliTextSecondary
import com.example.ui.theme.NeliThemeManager
import com.example.ui.theme.NeliWarmOrange
import kotlinx.coroutines.launch

/**
 * Redesigned "Me" Account & Settings Experience in NeliPlay's Signature
 * Vibrant Pink + Warm Orange + Subtle Black-Blue Palette (with full Light Mode support).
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

    // 1. Info Sub-Page (About / Help & FAQ / Privacy & Terms)
    val openInfo = activeInfoPage
    if (openInfo != null) {
        AccountInfoDetailScreen(
            pageType = openInfo,
            onBack = { activeInfoPage = null },
            modifier = modifier
        )
        return
    }

    // 2. Redesigned Settings Sub-Screen
    if (isSettingsOpen) {
        BackHandler { isSettingsOpen = false }
        NeliMeSettingsSubScreen(
            topPadding = safeTop,
            isSignedIn = currentUser != null,
            notificationsEnabled = accountPrefs.dailyMovieNotificationsEnabled,
            familyModeEnabled = NeliThemeManager.isFamilyModeEnabled,
            pipAllowed = NeliThemeManager.isPipModeAllowed,
            isLightMode = NeliThemeManager.isLightMode,
            qualityMode = selectedQualityMode,
            hasNewUpdate = releaseInfo.isNewUpdateAvailable,
            isCheckingUpdate = isCheckingUpdate,
            onBack = { isSettingsOpen = false },
            onToggleNotifications = { enabled ->
                NeliWatchProgressManager.setNotificationToggles(context, dailyMovies = enabled)
            },
            onCycleQuality = {
                val next = when (selectedQualityMode) {
                    "AUTO_ADAPTIVE" -> "DATA_SAVER"
                    "DATA_SAVER" -> "HD_QUALITY"
                    else -> "AUTO_ADAPTIVE"
                }
                selectedQualityMode = next
                onUpdateNetworkPreferences(next, firebaseConfig.allowMobileData)
            },
            onToggleFamilyMode = { enabled ->
                NeliThemeManager.setFamilyModeEnabled(context, enabled)
            },
            onTogglePip = { enabled ->
                NeliThemeManager.setPipModeAllowed(context, enabled)
            },
            onToggleLightMode = { enabled ->
                NeliThemeManager.setThemeMode(context, enabled)
            },
            onCheckUpdate = {
                if (!isCheckingUpdate) {
                    isCheckingUpdate = true
                    coroutineScope.launch {
                        runCatching {
                            NeliAppUpdateManager.checkForUpdates(context, triggeredByUser = true)
                        }
                        isCheckingUpdate = false
                    }
                }
            },
            onOpenInfoPage = { page ->
                isSettingsOpen = false
                activeInfoPage = page
            },
            onSignOut = {
                isSettingsOpen = false
                onSignOut()
            },
            modifier = modifier
        )
        return
    }

    val isLight = NeliThemeManager.isLightMode
    val cardBg = if (isLight) Color.White else Color(0xFF0C1428)
    val cardBorder = if (isLight) NeliPink.copy(alpha = 0.16f) else Color(0xFF1F3058)
    val dividerColor = if (isLight) Color(0x14FF2A85) else Color.White.copy(alpha = 0.08f)

    // Edit Display Name Dialog
    if (showEditNameDialog && currentUser != null) {
        val focusManager = LocalFocusManager.current
        val keyboard = LocalSoftwareKeyboardController.current
        val closeEdit = {
            focusManager.clearFocus(force = true)
            keyboard?.hide()
            showEditNameDialog = false
        }
        AlertDialog(
            onDismissRequest = closeEdit,
            containerColor = if (isLight) Color.White else NeliBlackBlueSurface,
            titleContentColor = NeliTextPrimary,
            textContentColor = NeliTextSecondary,
            shape = RoundedCornerShape(24.dp),
            title = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(NeliLogoGradientBrush),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Edit,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Text(
                        text = "Edit Profile Name",
                        fontWeight = FontWeight.ExtraBold,
                        color = NeliTextPrimary
                    )
                }
            },
            text = {
                OutlinedTextField(
                    value = editNameDraft,
                    onValueChange = { editNameDraft = it },
                    label = { Text("Display Name") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = NeliPink,
                        unfocusedBorderColor = cardBorder,
                        focusedLabelColor = NeliWarmOrange,
                        focusedTextColor = NeliTextPrimary,
                        unfocusedTextColor = NeliTextPrimary
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("edit_username_input")
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val trimmed = editNameDraft.trim()
                        if (trimmed.length >= 2) {
                            onUpdateUsername(trimmed)
                            closeEdit()
                        }
                    },
                    enabled = !isAuthLoading && editNameDraft.trim().length >= 2,
                    colors = ButtonDefaults.buttonColors(containerColor = NeliPink),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.testTag("save_username_button")
                ) {
                    Text("Save", color = Color.White, fontWeight = FontWeight.ExtraBold)
                }
            },
            dismissButton = {
                TextButton(onClick = closeEdit) {
                    Text("Cancel", color = NeliTextSecondary, fontWeight = FontWeight.SemiBold)
                }
            }
        )
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(NeliMainBackgroundBrush),
        contentAlignment = Alignment.TopCenter
    ) {
        // Subtle ambient Pink/Orange top glow
        if (!isLight) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(220.dp)
                    .background(
                        Brush.radialGradient(
                            colors = listOf(
                                NeliPink.copy(alpha = 0.18f),
                                NeliWarmOrange.copy(alpha = 0.08f),
                                Color.Transparent
                            ),
                            center = Offset(720f, 80f),
                            radius = 650f
                        )
                    )
            )
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 680.dp)
                .testTag("account_tab_screen"),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = safeTop,
                bottom = 110.dp
            ),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // ── Top Bar: Brand Title + Quick Settings Icon ──
            item(key = "me_top_bar") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(width = 4.dp, height = 22.dp)
                                .clip(RoundedCornerShape(99.dp))
                                .background(
                                    Brush.verticalGradient(listOf(NeliPink, NeliWarmOrange))
                                )
                        )
                        Text(
                            text = "Me",
                            color = NeliTextPrimary,
                            fontSize = 24.sp,
                            fontWeight = FontWeight.Black
                        )
                    }
                    IconButton(
                        onClick = { isSettingsOpen = true },
                        modifier = Modifier.testTag("me_top_settings_button")
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(cardBg)
                                .border(1.dp, cardBorder, CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Settings,
                                contentDescription = "Open Settings",
                                tint = NeliWarmOrange,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }

            // ── Atmospheric Hero Profile Card ──
            item(key = "me_profile_header") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(24.dp))
                        .background(
                            if (isLight) {
                                Brush.linearGradient(
                                    listOf(Color.White, Color(0xFFFFEFE9))
                                )
                            } else {
                                Brush.linearGradient(
                                    listOf(
                                        Color(0xFF151E3B),
                                        Color(0xFF0E162C),
                                        Color(0xFF1A1228)
                                    )
                                )
                            }
                        )
                        .border(
                            1.dp,
                            Brush.horizontalGradient(
                                listOf(
                                    NeliPink.copy(alpha = 0.55f),
                                    NeliWarmOrange.copy(alpha = 0.45f),
                                    NeliBlackBlueGlow.copy(alpha = 0.35f)
                                )
                            ),
                            RoundedCornerShape(24.dp)
                        )
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (currentUser != null) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            // Gradient-ringed avatar
                            Box(
                                modifier = Modifier
                                    .size(62.dp)
                                    .clip(CircleShape)
                                    .background(NeliLogoGradientBrush)
                                    .padding(2.5.dp)
                                    .clip(CircleShape)
                                    .background(if (isLight) Color(0xFFFFF0EA) else Color(0xFF0B1328)),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = currentUser.realName.trim().take(1).uppercase().ifBlank { "N" },
                                    color = NeliPink,
                                    fontSize = 24.sp,
                                    fontWeight = FontWeight.Black
                                )
                            }

                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = currentUser.realName,
                                        color = NeliTextPrimary,
                                        fontSize = 20.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                    Icon(
                                        imageVector = Icons.Default.Verified,
                                        contentDescription = "Verified Account",
                                        tint = NeliWarmOrange,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }

                                Text(
                                    text = currentUser.email.ifBlank { "Signed in with NeliPlay" },
                                    color = NeliTextSecondary,
                                    fontSize = 12.5.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )

                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(99.dp))
                                            .background(
                                                if (isPremiumActive) NeliLogoGradientBrush
                                                else Brush.horizontalGradient(
                                                    listOf(
                                                        NeliPink.copy(alpha = 0.16f),
                                                        NeliWarmOrange.copy(alpha = 0.16f)
                                                    )
                                                )
                                            )
                                            .padding(horizontal = 10.dp, vertical = 3.dp)
                                    ) {
                                        Text(
                                            text = if (isPremiumActive) "VIP MEMBER" else "NELIPLAY MEMBER",
                                            color = if (isPremiumActive) Color.White else NeliWarmOrange,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            letterSpacing = 0.6.sp
                                        )
                                    }
                                }
                            }

                            IconButton(
                                onClick = {
                                    editNameDraft = currentUser.realName
                                    onClearUsernameUpdateMessage()
                                    showEditNameDialog = true
                                },
                                modifier = Modifier.testTag("edit_username_button")
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(38.dp)
                                        .clip(CircleShape)
                                        .background(NeliPink.copy(alpha = 0.16f))
                                        .border(1.dp, NeliPink.copy(alpha = 0.35f), CircleShape),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Edit,
                                        contentDescription = "Edit Name",
                                        tint = NeliPink,
                                        modifier = Modifier.size(17.dp)
                                    )
                                }
                            }
                        }
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(56.dp)
                                    .clip(RoundedCornerShape(18.dp))
                                    .background(NeliLogoGradientBrush),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Person,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(28.dp)
                                )
                            }
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Text(
                                    text = "Sign in to NeliPlay",
                                    color = NeliTextPrimary,
                                    fontSize = 19.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "Sync your watchlist, history & VIP across devices",
                                    color = NeliTextSecondary,
                                    fontSize = 12.5.sp,
                                    lineHeight = 16.sp
                                )
                            }
                        }

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(NeliLogoButtonBrush)
                                .clickable(enabled = !isAuthLoading) {
                                    onClearAuthError()
                                    onSignInWithGoogle()
                                }
                                .testTag("me_login_cta_button"),
                            contentAlignment = Alignment.Center
                        ) {
                            if (isAuthLoading) {
                                CircularProgressIndicator(
                                    color = Color.White,
                                    strokeWidth = 2.2.dp,
                                    modifier = Modifier.size(20.dp)
                                )
                            } else {
                                Text(
                                    text = "Log In with Google",
                                    color = Color.White,
                                    fontSize = 14.5.sp,
                                    fontWeight = FontWeight.ExtraBold
                                )
                            }
                        }
                    }

                    if (!authError.isNullOrBlank()) {
                        Text(
                            text = authError,
                            color = NeliSunsetCoral,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(NeliPink.copy(alpha = 0.14f))
                                .padding(horizontal = 12.dp, vertical = 8.dp)
                        )
                    }

                    if (!usernameUpdateMessage.isNullOrBlank()) {
                        Text(
                            text = usernameUpdateMessage,
                            color = NeliWarmOrange,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(NeliWarmOrange.copy(alpha = 0.14f))
                                .clickable { onClearUsernameUpdateMessage() }
                                .padding(horizontal = 12.dp, vertical = 8.dp)
                        )
                    }
                }
            }

            // ── 3-Tile Quick Stats Bento Row (Watched • My List • Downloads) ──
            item(key = "me_quick_stats_bento") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    MeQuickStatBentoTile(
                        icon = Icons.Default.History,
                        label = "Watched",
                        count = watchedMovies.size.toString(),
                        accentColor = NeliPink,
                        cardBg = cardBg,
                        cardBorder = cardBorder,
                        onClick = { onOpenLibrarySection(LibrarySectionTab.WATCHED) },
                        testTag = "me_stat_watched",
                        modifier = Modifier.weight(1f)
                    )
                    MeQuickStatBentoTile(
                        icon = Icons.Default.Bookmark,
                        label = "My List",
                        count = watchlist.size.toString(),
                        accentColor = NeliWarmOrange,
                        cardBg = cardBg,
                        cardBorder = cardBorder,
                        onClick = { onOpenLibrarySection(LibrarySectionTab.MY_LIST) },
                        testTag = "me_row_my_list",
                        modifier = Modifier.weight(1f)
                    )
                    MeQuickStatBentoTile(
                        icon = Icons.Default.DownloadDone,
                        label = "Downloads",
                        count = downloadsCount.toString(),
                        accentColor = NeliBlackBlueGlow,
                        cardBg = cardBg,
                        cardBorder = cardBorder,
                        onClick = { onOpenLibrarySection(LibrarySectionTab.DOWNLOADS) },
                        testTag = "me_row_downloads",
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            // ── Watch History Horizontal Resume Shelf ──
            item(key = "me_history_card") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .background(cardBg)
                        .border(1.dp, cardBorder, RoundedCornerShape(20.dp))
                        .padding(vertical = 14.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier
                                .weight(1f)
                                .defaultMinSize(minHeight = 48.dp)
                                .clickable { onOpenLibrarySection(LibrarySectionTab.WATCHED) }
                        ) {
                            MeColoredIconBadge(
                                icon = Icons.Default.History,
                                accent = NeliPink
                            )
                            Column {
                                Text(
                                    text = "Watch History",
                                    color = NeliTextPrimary,
                                    fontSize = 15.5.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = if (watchedMovies.isEmpty()) "No recent items yet"
                                    else "${watchedMovies.size} recently watched",
                                    color = NeliTextSecondary,
                                    fontSize = 11.5.sp
                                )
                            }
                        }

                        if (watchedMovies.isNotEmpty()) {
                            Box(
                                modifier = Modifier
                                    .defaultMinSize(minHeight = 48.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { NeliWatchProgressManager.clearAllWatchHistory(context) }
                                    .padding(horizontal = 10.dp)
                                    .testTag("me_clear_history_btn"),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "Clear",
                                    color = NeliPink,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }

                    if (watchedMovies.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(10.dp))
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 14.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.testTag("me_history_horizontal_row")
                        ) {
                            items(
                                items = watchedMovies.take(12),
                                key = { "me_hist_${it.id}" }
                            ) { entry ->
                                MeHistoryThumbnailCard(
                                    entry = entry,
                                    onClick = { onResumeContinueWatching(entry) }
                                )
                            }
                        }
                    }
                }
            }

            // ── Preferences & Tools Card ──
            item(key = "me_settings_and_web_card") {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    MeSectionTitleLabel(title = "PREFERENCES & APP")
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(20.dp))
                            .background(cardBg)
                            .border(1.dp, cardBorder, RoundedCornerShape(20.dp))
                    ) {
                        MovieBoxMeListRow(
                            icon = Icons.Default.Settings,
                            iconAccent = NeliPink,
                            title = "Settings",
                            subtitle = "Notifications, Quality, Theme & Security",
                            trailingText = if (releaseInfo.isNewUpdateAvailable) "New Update" else null,
                            trailingHighlight = releaseInfo.isNewUpdateAvailable,
                            onClick = { isSettingsOpen = true },
                            testTag = "me_row_settings"
                        )
                        HorizontalDivider(color = dividerColor, modifier = Modifier.padding(horizontal = 16.dp))
                        MovieBoxMeListRow(
                            icon = Icons.Default.Language,
                            iconAccent = NeliWarmOrange,
                            title = "Open NeliPlay Website",
                            subtitle = "neliplay.ai.studio",
                            onClick = {
                                runCatching {
                                    context.startActivity(
                                        Intent(Intent.ACTION_VIEW, Uri.parse("https://neliplay.ai.studio/"))
                                    )
                                }
                            },
                            testTag = "me_row_website"
                        )
                    }
                }
            }

            // ── Midnight 18+ Security Card ──
            item(key = "me_midnight_security_card") {
                MidnightSecurityMeCard(
                    cardBg = cardBg,
                    cardBorder = cardBorder,
                    dividerColor = dividerColor
                )
            }
        }
    }
}

@Composable
private fun MeQuickStatBentoTile(
    icon: ImageVector,
    label: String,
    count: String,
    accentColor: Color,
    cardBg: Color,
    cardBorder: Color,
    onClick: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .background(cardBg)
            .border(1.dp, cardBorder, RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 14.dp)
            .testTag(testTag),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        MeColoredIconBadge(icon = icon, accent = accentColor, size = 38.dp)
        Text(
            text = count,
            color = NeliTextPrimary,
            fontSize = 18.sp,
            fontWeight = FontWeight.Black,
            maxLines = 1
        )
        Text(
            text = label,
            color = NeliTextSecondary,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
internal fun MeColoredIconBadge(
    icon: ImageVector,
    accent: Color,
    size: androidx.compose.ui.unit.Dp = 38.dp
) {
    Box(
        modifier = Modifier
            .size(size)
            .clip(RoundedCornerShape(12.dp))
            .background(accent.copy(alpha = 0.16f))
            .border(0.8.dp, accent.copy(alpha = 0.32f), RoundedCornerShape(12.dp)),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = accent,
            modifier = Modifier.size(size * 0.52f)
        )
    }
}

@Composable
internal fun MeSectionTitleLabel(
    title: String,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(NeliLogoGradientBrush)
        )
        Text(
            text = title,
            color = NeliTextMuted,
            fontSize = 11.sp,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = 1.1.sp
        )
    }
}

@Composable
private fun MovieBoxMeListRow(
    icon: ImageVector,
    iconAccent: Color = NeliPink,
    title: String,
    subtitle: String? = null,
    trailingText: String? = null,
    trailingHighlight: Boolean = false,
    onClick: () -> Unit,
    testTag: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 60.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.weight(1f)
        ) {
            MeColoredIconBadge(icon = icon, accent = iconAccent)
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = title,
                    color = NeliTextPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        color = NeliTextSecondary,
                        fontSize = 11.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (!trailingText.isNullOrBlank()) {
                if (trailingHighlight) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(99.dp))
                            .background(NeliLogoGradientBrush)
                            .padding(horizontal = 9.dp, vertical = 3.dp)
                    ) {
                        Text(
                            text = trailingText,
                            color = Color.White,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                } else {
                    Text(
                        text = trailingText,
                        color = NeliTextSecondary,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = NeliTextMuted,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
private fun MeHistoryThumbnailCard(
    entry: ContinueWatchingEntry,
    onClick: () -> Unit
) {
    val context = LocalContext.current
    val progress = remember(entry.lastPositionMs, entry.durationMs) {
        if (entry.durationMs > 0L) (entry.lastPositionMs.toFloat() / entry.durationMs.toFloat()).coerceIn(0.05f, 1f)
        else 0.35f
    }

    Column(
        modifier = Modifier
            .width(156.dp)
            .clickable(onClick = onClick)
            .testTag("me_history_card_${entry.id}"),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(12.dp))
                .background(NeliBlackBlueElevated)
                .border(0.8.dp, NeliPink.copy(alpha = 0.25f), RoundedCornerShape(12.dp))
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
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(NeliLogoGradientBrush),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.PlayArrow,
                    contentDescription = "Resume ${entry.title}",
                    tint = Color.White,
                    modifier = Modifier.size(20.dp)
                )
            }
            LinearProgressIndicator(
                progress = { progress },
                color = NeliPink,
                trackColor = Color.White.copy(alpha = 0.22f),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(3.5.dp)
            )
        }

        Text(
            text = entry.title,
            color = NeliTextPrimary,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * Full-Screen Settings Sub-Page accessible from the "Me" screen.
 * Designed in NeliPlay's Pink + Warm Orange + Subtle Black-Blue palette.
 */
@Composable
fun NeliMeSettingsSubScreen(
    topPadding: androidx.compose.ui.unit.Dp,
    isSignedIn: Boolean,
    notificationsEnabled: Boolean,
    familyModeEnabled: Boolean,
    pipAllowed: Boolean,
    isLightMode: Boolean,
    qualityMode: String,
    hasNewUpdate: Boolean,
    isCheckingUpdate: Boolean,
    onBack: () -> Unit,
    onToggleNotifications: (Boolean) -> Unit,
    onCycleQuality: () -> Unit,
    onToggleFamilyMode: (Boolean) -> Unit,
    onTogglePip: (Boolean) -> Unit,
    onToggleLightMode: (Boolean) -> Unit,
    onCheckUpdate: () -> Unit,
    onOpenInfoPage: (AccountInfoPageType) -> Unit,
    onSignOut: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isLight = NeliThemeManager.isLightMode
    val cardBg = if (isLight) Color.White else Color(0xFF0C1428)
    val cardBorder = if (isLight) NeliPink.copy(alpha = 0.16f) else Color(0xFF1F3058)
    val dividerColor = if (isLight) Color(0x14FF2A85) else Color.White.copy(alpha = 0.08f)

    val qualityLabel = when (qualityMode) {
        "DATA_SAVER" -> "Data Saver"
        "HD_QUALITY" -> "HD 1080p"
        else -> "Auto"
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(NeliMainBackgroundBrush),
        contentAlignment = Alignment.TopCenter
    ) {
        if (!isLight) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(210.dp)
                    .background(
                        Brush.radialGradient(
                            colors = listOf(
                                NeliWarmOrange.copy(alpha = 0.16f),
                                NeliPink.copy(alpha = 0.10f),
                                Color.Transparent
                            ),
                            center = Offset(180f, 60f),
                            radius = 600f
                        )
                    )
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 680.dp)
                .padding(top = topPadding)
                .testTag("me_settings_subscreen")
        ) {
            // Top Bar with 48dp Back Button
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.testTag("settings_back_button")
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(cardBg)
                            .border(1.dp, cardBorder, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                            tint = NeliTextPrimary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.width(6.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Settings",
                        color = NeliTextPrimary,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Black
                    )
                    Text(
                        text = "Playback, theme, notifications & privacy",
                        color = NeliTextSecondary,
                        fontSize = 12.sp
                    )
                }
            }

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 110.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // ── Section 1: Playback & Experience ──
                item(key = "settings_playback_group") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        MeSectionTitleLabel(title = "PLAYBACK & DISPLAY")
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(20.dp))
                                .background(cardBg)
                                .border(1.dp, cardBorder, RoundedCornerShape(20.dp))
                        ) {
                            MovieBoxSettingsSwitchRow(
                                icon = Icons.Default.NotificationsActive,
                                iconAccent = NeliPink,
                                title = "Movie Notifications",
                                subtitle = "New uploads, releases & reminders",
                                checked = notificationsEnabled,
                                onCheckedChange = onToggleNotifications,
                                testTag = "settings_toggle_notifications"
                            )
                            HorizontalDivider(color = dividerColor, modifier = Modifier.padding(horizontal = 16.dp))
                            MovieBoxSettingsActionRow(
                                icon = Icons.Default.HighQuality,
                                iconAccent = NeliWarmOrange,
                                title = "Playback Quality",
                                subtitle = "Tap to switch streaming resolution",
                                trailingText = qualityLabel,
                                trailingPill = true,
                                onClick = onCycleQuality,
                                testTag = "settings_row_quality"
                            )
                            HorizontalDivider(color = dividerColor, modifier = Modifier.padding(horizontal = 16.dp))
                            MovieBoxSettingsSwitchRow(
                                icon = Icons.Default.FamilyRestroom,
                                iconAccent = NeliSunsetCoral,
                                title = "Family Mode",
                                subtitle = "Filter mature content for kids",
                                checked = familyModeEnabled,
                                onCheckedChange = onToggleFamilyMode,
                                testTag = "settings_toggle_family"
                            )
                            HorizontalDivider(color = dividerColor, modifier = Modifier.padding(horizontal = 16.dp))
                            MovieBoxSettingsSwitchRow(
                                icon = Icons.Default.PictureInPictureAlt,
                                iconAccent = NeliBlackBlueGlow,
                                title = "Auto Miniplayer (PiP)",
                                subtitle = "Keep playing when switching apps",
                                checked = pipAllowed,
                                onCheckedChange = onTogglePip,
                                testTag = "settings_toggle_pip"
                            )
                            HorizontalDivider(color = dividerColor, modifier = Modifier.padding(horizontal = 16.dp))
                            MovieBoxSettingsSwitchRow(
                                icon = if (isLightMode) Icons.Default.LightMode else Icons.Default.DarkMode,
                                iconAccent = NeliWarmOrange,
                                title = "Light Mode",
                                subtitle = if (isLightMode) "Pearl Light active" else "Midnight Black-Blue active",
                                checked = isLightMode,
                                onCheckedChange = onToggleLightMode,
                                testTag = "settings_toggle_light_mode"
                            )
                        }
                    }
                }

                // ── Section 2: Midnight 18+ Security ──
                item(key = "settings_midnight_security") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        MeSectionTitleLabel(title = "PRIVACY & SECURITY")
                        MidnightSecurityMeCard(
                            cardBg = cardBg,
                            cardBorder = cardBorder,
                            dividerColor = dividerColor
                        )
                    }
                }

                // ── Section 3: App Info & Support ──
                item(key = "settings_about_group") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        MeSectionTitleLabel(title = "APP & SUPPORT")
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(20.dp))
                                .background(cardBg)
                                .border(1.dp, cardBorder, RoundedCornerShape(20.dp))
                        ) {
                            MovieBoxSettingsActionRow(
                                icon = Icons.Default.CloudSync,
                                iconAccent = NeliWarmOrange,
                                title = "Check for Update",
                                subtitle = "Keep NeliPlay fast & up to date",
                                trailingText = when {
                                    isCheckingUpdate -> "Checking..."
                                    hasNewUpdate -> "New Version"
                                    else -> "Latest"
                                },
                                trailingHighlight = hasNewUpdate,
                                trailingPill = true,
                                onClick = onCheckUpdate,
                                testTag = "settings_row_check_update"
                            )
                            HorizontalDivider(color = dividerColor, modifier = Modifier.padding(horizontal = 16.dp))
                            MovieBoxSettingsActionRow(
                                icon = Icons.Default.Info,
                                iconAccent = NeliPink,
                                title = "About NeliPlay",
                                onClick = { onOpenInfoPage(AccountInfoPageType.ABOUT_NELIPLAY) },
                                testTag = "settings_row_about"
                            )
                            HorizontalDivider(color = dividerColor, modifier = Modifier.padding(horizontal = 16.dp))
                            MovieBoxSettingsActionRow(
                                icon = Icons.Default.Policy,
                                iconAccent = NeliBlackBlueGlow,
                                title = "Privacy Policy & Terms",
                                onClick = { onOpenInfoPage(AccountInfoPageType.PRIVACY_TERMS) },
                                testTag = "settings_row_privacy"
                            )
                            HorizontalDivider(color = dividerColor, modifier = Modifier.padding(horizontal = 16.dp))
                            MovieBoxSettingsActionRow(
                                icon = Icons.AutoMirrored.Filled.HelpOutline,
                                iconAccent = NeliSunsetCoral,
                                title = "Help Center & FAQ",
                                onClick = { onOpenInfoPage(AccountInfoPageType.HELP_FAQ) },
                                testTag = "settings_row_help"
                            )
                        }
                    }
                }

                // ── Sign Out Button ──
                if (isSignedIn) {
                    item(key = "settings_logout") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 52.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .background(NeliPink.copy(alpha = 0.14f))
                                .border(1.dp, NeliPink.copy(alpha = 0.40f), RoundedCornerShape(16.dp))
                                .clickable(onClick = onSignOut)
                                .padding(horizontal = 16.dp, vertical = 14.dp)
                                .testTag("settings_logout_button"),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.Logout,
                                contentDescription = null,
                                tint = NeliPink,
                                modifier = Modifier.size(19.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Log Out",
                                color = NeliPink,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MovieBoxSettingsActionRow(
    icon: ImageVector,
    iconAccent: Color,
    title: String,
    subtitle: String? = null,
    trailingText: String? = null,
    trailingHighlight: Boolean = false,
    trailingPill: Boolean = false,
    onClick: () -> Unit,
    testTag: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 60.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.weight(1f)
        ) {
            MeColoredIconBadge(icon = icon, accent = iconAccent)
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = title,
                    color = NeliTextPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        color = NeliTextSecondary,
                        fontSize = 11.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (!trailingText.isNullOrBlank()) {
                if (trailingPill) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(99.dp))
                            .background(
                                if (trailingHighlight) NeliLogoGradientBrush
                                else Brush.horizontalGradient(
                                    listOf(
                                        NeliWarmOrange.copy(alpha = 0.16f),
                                        NeliPink.copy(alpha = 0.12f)
                                    )
                                )
                            )
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = trailingText,
                            color = if (trailingHighlight) Color.White else NeliWarmOrange,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                } else {
                    Text(
                        text = trailingText,
                        color = if (trailingHighlight) NeliWarmOrange else NeliTextSecondary,
                        fontSize = 13.sp,
                        fontWeight = if (trailingHighlight) FontWeight.Bold else FontWeight.Medium
                    )
                }
            }
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = NeliTextMuted,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
private fun MovieBoxSettingsSwitchRow(
    icon: ImageVector,
    iconAccent: Color,
    title: String,
    subtitle: String? = null,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String
) {
    val isLight = NeliThemeManager.isLightMode
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 60.dp)
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 14.dp, vertical = 10.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.weight(1f)
        ) {
            MeColoredIconBadge(icon = icon, accent = iconAccent)
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = title,
                    color = NeliTextPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        color = NeliTextSecondary,
                        fontSize = 11.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
        Spacer(modifier = Modifier.width(8.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = NeliPink,
                uncheckedThumbColor = if (isLight) Color.White else Color(0xFFBCC6DD),
                uncheckedTrackColor = if (isLight) Color(0xFFE5D4CF) else Color(0xFF1D2B4D),
                uncheckedBorderColor = Color.Transparent
            )
        )
    }
}

/**
 * Midnight 18+ Security & Lock Settings Card in the Me/Settings screen.
 * Allows managing inactivity auto-lock timeout, changing custom Midnight PIN,
 * or resetting forgotten Midnight PIN with Birthday Date (when device lock is off).
 */
@Composable
fun MidnightSecurityMeCard(
    cardBg: Color,
    cardBorder: Color = NeliBorder,
    dividerColor: Color
) {
    val context = LocalContext.current
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    val isLight = NeliThemeManager.isLightMode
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
            containerColor = if (isLight) Color.White else NeliBlackBlueSurface,
            titleContentColor = NeliTextPrimary,
            textContentColor = NeliTextSecondary,
            shape = RoundedCornerShape(24.dp),
            title = { Text("Change Midnight PIN", fontWeight = FontWeight.ExtraBold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = currentPin,
                        onValueChange = { currentPin = it; errorMsg = null },
                        label = { Text("Current PIN / Password") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth().testTag("me_change_pin_current")
                    )
                    OutlinedTextField(
                        value = newPin,
                        onValueChange = { newPin = it; errorMsg = null },
                        label = { Text("New PIN (min 4 characters)") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth().testTag("me_change_pin_new")
                    )
                    OutlinedTextField(
                        value = confirmPin,
                        onValueChange = { confirmPin = it; errorMsg = null },
                        label = { Text("Confirm New PIN") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth().testTag("me_change_pin_confirm")
                    )
                    if (!errorMsg.isNullOrBlank()) {
                        Text(errorMsg!!, color = NeliSunsetCoral, fontSize = 12.sp)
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
                    colors = ButtonDefaults.buttonColors(containerColor = NeliPink),
                    shape = RoundedCornerShape(12.dp)
                ) { Text("Update PIN", color = Color.White, fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = closeChangePin) { Text("Cancel", color = NeliTextSecondary) }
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
            containerColor = if (isLight) Color.White else NeliBlackBlueSurface,
            titleContentColor = NeliTextPrimary,
            textContentColor = NeliTextSecondary,
            shape = RoundedCornerShape(24.dp),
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
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth().testTag("me_reset_pin_dob")
                    )
                    OutlinedTextField(
                        value = newPin,
                        onValueChange = { newPin = it; errorMsg = null },
                        label = { Text("New Midnight PIN (min 4 chars)") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth().testTag("me_reset_pin_new")
                    )
                    OutlinedTextField(
                        value = confirmPin,
                        onValueChange = { confirmPin = it; errorMsg = null },
                        label = { Text("Confirm New PIN") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth().testTag("me_reset_pin_confirm")
                    )
                    if (!errorMsg.isNullOrBlank()) {
                        Text(errorMsg!!, color = NeliSunsetCoral, fontSize = 12.sp)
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
                    colors = ButtonDefaults.buttonColors(containerColor = NeliPink),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.testTag("me_reset_pin_submit")
                ) { Text("Reset Password", color = Color.White, fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = closeBirthdayReset) { Text("Cancel", color = NeliTextSecondary) }
            }
        )
    }

    if (showReRegisterConfirm) {
        AlertDialog(
            onDismissRequest = { showReRegisterConfirm = false },
            containerColor = if (isLight) Color.White else NeliBlackBlueSurface,
            titleContentColor = NeliTextPrimary,
            textContentColor = NeliTextSecondary,
            shape = RoundedCornerShape(24.dp),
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
                    colors = ButtonDefaults.buttonColors(containerColor = NeliPink),
                    shape = RoundedCornerShape(12.dp)
                ) { Text("Clear & Re-register", color = Color.White) }
            },
            dismissButton = {
                TextButton(onClick = { showReRegisterConfirm = false }) { Text("Cancel", color = NeliTextSecondary) }
            }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(cardBg)
            .border(1.dp, cardBorder, RoundedCornerShape(20.dp))
            .testTag("me_midnight_security_card")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            MeColoredIconBadge(icon = Icons.Default.Lock, accent = NeliPink)
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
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
                    fontSize = 12.sp,
                    lineHeight = 16.sp
                )
            }
        }

        if (!statusBanner.isNullOrBlank()) {
            Text(
                text = statusBanner!!,
                color = NeliWarmOrange,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp)
            )
        }

        HorizontalDivider(color = dividerColor, modifier = Modifier.padding(horizontal = 14.dp))

        // Auto-lock inactivity timeout options
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "Auto-Lock Timeout",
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
                            .defaultMinSize(minHeight = 48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(
                                if (selected) NeliLogoGradientBrush
                                else Brush.horizontalGradient(
                                    listOf(
                                        if (isLight) Color(0xFFFFEFE9) else Color(0xFF14203B),
                                        if (isLight) Color(0xFFFFEFE9) else Color(0xFF14203B)
                                    )
                                )
                            )
                            .border(
                                width = 1.dp,
                                color = if (selected) Color.Transparent else cardBorder,
                                shape = RoundedCornerShape(12.dp)
                            )
                            .clickable {
                                selectedTimeoutMs = ms
                                NeliMidnightSecurityManager.setSessionTimeoutMs(context, ms)
                            }
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = label,
                            color = if (selected) Color.White else NeliTextSecondary,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Bold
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
                    iconAccent = NeliPink,
                    title = "Change Midnight PIN",
                    trailingText = "Configured",
                    onClick = { showChangePinDialog = true },
                    testTag = "me_row_change_midnight_pin"
                )
            }
            HorizontalDivider(color = dividerColor, modifier = Modifier.padding(horizontal = 14.dp))
            MovieBoxMeListRow(
                icon = Icons.Default.LockReset,
                iconAccent = NeliWarmOrange,
                title = "Reset Midnight Password",
                subtitle = "Verify with registered birthday",
                trailingText = if (hasCustomPin) "Verify DOB" else "Set up",
                trailingHighlight = true,
                onClick = { showBirthdayResetDialog = true },
                testTag = "me_row_reset_midnight_birthday"
            )
            if (hasCustomPin || isAgeVerified) {
                HorizontalDivider(color = dividerColor, modifier = Modifier.padding(horizontal = 14.dp))
                MovieBoxMeListRow(
                    icon = Icons.Default.DeleteOutline,
                    iconAccent = NeliSunsetCoral,
                    title = "Clear Local Midnight Registration",
                    onClick = { showReRegisterConfirm = true },
                    testTag = "me_row_clear_midnight_pin"
                )
            }
        }
    }
}
