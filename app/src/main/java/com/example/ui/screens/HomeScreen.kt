package com.example.ui.screens

import android.app.Activity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import com.example.ads.NeliUnityBannerAd
import com.example.ads.NeliAdManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.ui.res.painterResource
import com.example.R
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material.icons.filled.CastConnected
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.WorkspacePremium
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import coil.request.CachePolicy
import coil.request.ImageRequest
import com.example.data.AdminBannerPlacement
import com.example.data.ChannelRepository
import com.example.data.MediaContentRepository
import com.example.data.NeliAdminManager
import com.example.data.NeliSubscriptionManager
import com.example.data.OfflineDownloadManager
import androidx.compose.runtime.mutableLongStateOf
import com.example.model.DownloadQualityOption
import com.example.model.LiveChannel
import com.example.model.MediaContent
import com.example.player.NeliCastManager
import androidx.compose.foundation.layout.fillMaxHeight
import com.example.ui.NeliViewModel
import com.example.ui.components.BottomNavTab
import com.example.ui.components.ChannelCard
import com.example.ui.components.LiveIndicatorBadge
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import com.example.ui.components.NeliBottomBar
import com.example.ui.components.NeliTabletFloatingBottomNav
import com.example.ui.components.NeliTabletNavigationRail
import com.example.ui.components.NeliHomepageAutoUpdatePopupDialog
import com.example.ui.components.TopNavBar
import androidx.compose.ui.text.TextStyle
import com.example.ui.theme.NeliBackground
import com.example.ui.theme.NeliMainBackgroundBrush
import com.example.ui.theme.NeliGenreCyan
import com.example.ui.theme.NeliLiveRed
import com.example.ui.theme.NeliLogoButtonBrush
import com.example.ui.theme.NeliLogoGradientBrush
import com.example.ui.theme.NeliLogoVerticalBarBrush
import com.example.ui.theme.NeliMagenta
import com.example.ui.theme.NeliNeonCyan
import com.example.ui.theme.NeliSurface
import com.example.ui.theme.NeliSurfaceVariant
import com.example.ui.theme.NeliTextPrimary
import com.example.ui.theme.NeliTextSecondary
import com.example.ui.theme.NeliThemeManager
import com.example.ui.theme.rememberNeliScreenProfile
import com.example.ui.tv.NeliTvAppRoot
import com.example.ui.tv.NeliTvDetector
import com.example.ui.tv.tvGeminiFocusable
import com.example.ui.tv.tvPlayerControlFocus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun HomeScreen(
    onChannelSelected: (LiveChannel) -> Unit,
    modifier: Modifier = Modifier,
    neliViewModel: NeliViewModel = viewModel(),
    sharedInlinePlayerController: com.example.player.LivePlayerController? = null,
    onAcquireInlinePlayer: ((LiveChannel) -> com.example.player.LivePlayerController)? = null,
    onExpandInlineToFullscreen: ((LiveChannel) -> Unit)? = null,
    onReleaseInlinePlayer: (() -> Unit)? = null,
    initialShowPremium: Boolean = false,
    onConsumeInitialShowPremium: () -> Unit = {},
    onOpenNeliAi: () -> Unit = {},
    onOpenLocalVideos: (List<android.net.Uri>) -> Unit = {},
    externalTvVoiceSearchTick: Int = 0
) {
    val context = LocalContext.current
    val isTvDevice = remember(context) {
        NeliTvDetector.isTelevision(context)
    }
    val localVideoPickerLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        contract = androidx.activity.result.contract.ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            onOpenLocalVideos(uris)
        }
    }
    val completedDownloadPopup by OfflineDownloadManager.downloadCompletedPopup.collectAsState()
    val discoverySearchQuery by neliViewModel.discoverySearchQuery.collectAsState()
    LaunchedEffect(completedDownloadPopup?.timestamp) {
        if (completedDownloadPopup != null) {
            delay(6_000L)
            OfflineDownloadManager.dismissCompletedPopup()
        }
    }
    val isOfflineMode by neliViewModel.isOfflineMode.collectAsState()
    val selectedTab by neliViewModel.selectedTab.collectAsState()
    val refreshFeedbackMessage by neliViewModel.refreshFeedbackMessage.collectAsState()
    val networkRestoredTick by neliViewModel.networkRestoredTick.collectAsState()
    LaunchedEffect(refreshFeedbackMessage) {
        if (!refreshFeedbackMessage.isNullOrBlank()) {
            delay(2_600L)
            neliViewModel.clearRefreshFeedback()
        }
    }

    var previousTab by remember { mutableStateOf(selectedTab) }
    LaunchedEffect(selectedTab) {
        if (previousTab == BottomNavTab.DISCOVERY && selectedTab != BottomNavTab.DISCOVERY) {
            val pendingQ = neliViewModel.discoverySearchQuery.value.trim()
            if (pendingQ.length >= 2) {
                saveRecentSearch(context, pendingQ)
            }
            neliViewModel.updateDiscoverySearchQuery("")
        }
        previousTab = selectedTab
    }

    // Android Smart TV is 100% free with no Account/Login/Premium screen
    LaunchedEffect(isTvDevice, selectedTab) {
        if (isTvDevice && selectedTab == BottomNavTab.ACCOUNT) {
            neliViewModel.selectTab(BottomNavTab.HOME)
        }
    }

    var searchQuery by rememberSaveable { mutableStateOf("") }
    val selectedLiveCategory by neliViewModel.selectedLiveCategory.collectAsState()
    val homeTopTab by neliViewModel.homeTopTab.collectAsState()
    val selectedLanguageFilter by neliViewModel.selectedLanguageFilter.collectAsState()
    var selectedDiscoveryFilter by rememberSaveable { mutableStateOf("All") }
    var selectedSearchCategory by rememberSaveable { mutableStateOf("All") }
    var isSearchOpen by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(isSearchOpen) {
        if (!isSearchOpen && searchQuery.isNotBlank()) {
            searchQuery = ""
        }
    }
    val activeGenrePage by neliViewModel.activeGenrePage.collectAsState()
    var activeLibrarySection by rememberSaveable { mutableStateOf(LibrarySectionTab.DOWNLOADS) }
    val pendingGenreFilter by neliViewModel.pendingGenreFilter.collectAsState()
    val pendingLibrarySection by neliViewModel.pendingLibrarySection.collectAsState()
    val pendingLockedChannelPrompt by neliViewModel.pendingLockedChannelPrompt.collectAsState()

    LaunchedEffect(pendingLibrarySection) {
        val target = pendingLibrarySection ?: return@LaunchedEffect
        activeLibrarySection = target
        isSearchOpen = false
        neliViewModel.consumeLibrarySection()
    }


    LaunchedEffect(pendingGenreFilter) {
        if (!pendingGenreFilter.isNullOrBlank()) {
            isSearchOpen = false
            neliViewModel.openGenrePage(pendingGenreFilter)
            neliViewModel.consumeGenreFilter()
        }
    }

    LaunchedEffect(externalTvVoiceSearchTick) {
        if (externalTvVoiceSearchTick > 0 && isTvDevice) {
            isSearchOpen = false
            neliViewModel.closeGenrePage()
            neliViewModel.selectTab(BottomNavTab.DISCOVERY)
        }
    }

    val liveChannels by neliViewModel.liveChannels.collectAsState()
    val mediaCatalog by neliViewModel.mediaCatalog.collectAsState()
    val episodesCatalog by neliViewModel.episodesCatalog.collectAsState()
    val catalogRotationSeed by neliViewModel.catalogRotationSeed.collectAsState()
    val isRefreshingLiveTv by neliViewModel.isRefreshingLiveTv.collectAsState()
    val isRefreshingDiscovery by neliViewModel.isRefreshingDiscovery.collectAsState()
    val selectedMediaId by neliViewModel.selectedMediaId.collectAsState()
    val downloads by neliViewModel.downloads.collectAsState()
    val downloadProgress by neliViewModel.downloadProgress.collectAsState()
    val downloadedIds by neliViewModel.downloadedIds.collectAsState()
    val downloadingIds by neliViewModel.downloadingIds.collectAsState()
    val downloadBannerMessage by neliViewModel.downloadBannerMessage.collectAsState()
    val watchlist by neliViewModel.watchlistItems.collectAsState()
    val watchlistIds by neliViewModel.watchlistIds.collectAsState()
    val firebaseConfig by neliViewModel.firebaseConfig.collectAsState()
    val currentUser by neliViewModel.currentUser.collectAsState()
    val authError by neliViewModel.authError.collectAsState()
    val usernameUpdateMessage by neliViewModel.usernameUpdateMessage.collectAsState()
    val isAuthLoading by neliViewModel.isAuthLoading.collectAsState()

    val connectedCastDevice by NeliCastManager.connectedDevice.collectAsState()
    val isCastActive = connectedCastDevice != null
    val activeAdminSms by NeliAdminManager.activeAdminSms.collectAsState()
    val adminSmsMessage = activeAdminSms?.message.orEmpty()
    val adminBannerPlacement by NeliAdminManager.adminBannerPlacement.collectAsState()
    val subState by NeliSubscriptionManager.subscriptionState.collectAsState()
    val isPremiumActive = subState.isActiveNow ||
        com.example.data.NeliFreeForeverAccountsManager.isSpecialAdFreeUser(currentUser)
    val lockedChannelIds by NeliAdminManager.lockedChannelIds.collectAsState()
    val lockAllForFree by NeliAdminManager.areAllChannelsLocked.collectAsState()

    var showCastDialog by rememberSaveable { mutableStateOf(false) }
    var lockedChannelToPrompt by remember { mutableStateOf<LiveChannel?>(null) }
    var pendingUnlockedChannelAfterPayment by remember { mutableStateOf<LiveChannel?>(null) }

    LaunchedEffect(pendingLockedChannelPrompt, isTvDevice) {
        val locked = pendingLockedChannelPrompt ?: return@LaunchedEffect
        if (!isTvDevice) {
            isSearchOpen = false
            lockedChannelToPrompt = locked
        }
        neliViewModel.consumeLockedChannelPrompt()
    }

    // Evaluate subscription status & expiry efficiently (sleeps up to 60s instead of waking Main Thread every 1s)
    LaunchedEffect(subState.isVerified, subState.expiresAtMs, lockAllForFree, lockedChannelIds) {
        withContext(Dispatchers.IO) {
            NeliSubscriptionManager.expireSubscriptionIfNeeded(context)
        }
        if (subState.isVerified && subState.expiresAtMs > 0L) {
            while (true) {
                val remaining = subState.expiresAtMs - System.currentTimeMillis()
                if (remaining <= 0L) {
                    withContext(Dispatchers.IO) {
                        NeliSubscriptionManager.expireSubscriptionIfNeeded(context)
                    }
                    break
                }
                delay(minOf(remaining + 250L, 60_000L).coerceAtLeast(1_000L))
                withContext(Dispatchers.IO) {
                    NeliSubscriptionManager.expireSubscriptionIfNeeded(context)
                }
            }
        }
    }

    var lastTappedLiveChannelId by remember { mutableStateOf("") }
    var lastTappedLiveChannelMs by remember { mutableLongStateOf(0L) }
    var pendingQuickDownloadMedia by remember { mutableStateOf<MediaContent?>(null) }
    var quickDownloadSelectedQuality by remember { mutableStateOf(DownloadQualityOption.STANDARD_480P) }

    val handleChannelSelection: (LiveChannel) -> Unit = { ch ->
        val nowMs = System.currentTimeMillis()
        val isDuplicateRapidTap = ch.id == lastTappedLiveChannelId && (nowMs - lastTappedLiveChannelMs) < 700L
        if (!isDuplicateRapidTap) {
            lastTappedLiveChannelId = ch.id
            lastTappedLiveChannelMs = nowMs
            val isLocalOfflineFile = ch.id.startsWith("dl_") || ch.streamUrl.startsWith("file:", ignoreCase = true)
            val isChannelLockedNow = !isLocalOfflineFile && ch.isLiveBroadcast &&
                NeliAdminManager.isChannelLockedForUser(
                    channelId = ch.id,
                    channelObj = ch,
                    currentUser = currentUser,
                    isPremiumActive = isPremiumActive,
                    nowMs = nowMs,
                    context = context
                )
            if (isChannelLockedNow) {
                lockedChannelToPrompt = ch
                pendingUnlockedChannelAfterPayment = ch
            } else {
                lockedChannelToPrompt = null
                pendingUnlockedChannelAfterPayment = null
                if (isCastActive) {
                    NeliCastManager.startCastingMedia(
                        channel = ch,
                        currentUser = currentUser,
                        context = context
                    )
                    // Stream and audio play on the Smart TV; phone acts as remote control and remains free for user
                } else {
                    neliViewModel.markPlaybackOriginatedFromDetails(selectedMediaId != null)
                    onChannelSelected(ch)
                }
            }
        }
    }

    var pendingLockedMidnightMedia by remember { mutableStateOf<MediaContent?>(null) }
    var midnightPinInput by remember { mutableStateOf("") }
    var midnightPinError by remember { mutableStateOf<String?>(null) }

    val tvDirectPlayScope = rememberCoroutineScope()
    val openMediaUnchecked: (MediaContent) -> Unit = { rawMedia ->
        // O(1) lookup first so tapping a movie/search item NEVER freezes the main thread scanning the full catalog.
        // Only insert into catalog when missing, or merge off-main when already playable.
        val existingInCatalog = MediaContentRepository.getMediaById(rawMedia.id)
        val media = if (existingInCatalog != null) {
            existingInCatalog
        } else if (rawMedia.hasPlayableStream) {
            tvDirectPlayScope.launch(kotlinx.coroutines.Dispatchers.Default) {
                MediaContentRepository.ensureMediaInCatalog(rawMedia)
            }
            rawMedia
        } else {
            MediaContentRepository.ensureMediaInCatalog(rawMedia)
        }
        val hasDirectPlayable = media.hasPlayableStream
        if (!hasDirectPlayable) {
            // Never launch PlayerScreen for metadata-only/upcoming items without a stream URL
            neliViewModel.openMediaDetails(media.id)
        } else if (isTvDevice) {
            val distinctLanguages = MediaContentRepository.findAllLanguageVersionsInCatalog(media)
                .map { it.audioLanguage }
                .filter { it.isNotBlank() && !it.equals("Unknown Language", ignoreCase = true) }
                .distinct()
            if (distinctLanguages.size > 1 && !media.isShortDrama) {
                neliViewModel.openMediaDetails(media.id)
            } else {
                // Single-language Android TV content opens directly into fullscreen landscape player in 0ms
                // whenever a playable stream or cached episode is already ready (no pre-playback network block!).
                val cachedSeriesEps = if (media.isSeries) {
                    MediaContentRepository.getEpisodesForSeries(media.id)
                } else {
                    emptyList()
                }
                val instantPlayable = when {
                    media.isSeries && cachedSeriesEps.isNotEmpty() ->
                        cachedSeriesEps.first().toPlayableChannel(media.title)
                    !media.isSeries && media.hasPlayableStream ->
                        media.toPlayableChannel()
                    else -> null
                }
                if (instantPlayable != null && instantPlayable.streamUrl.isNotBlank()) {
                    val resolved = OfflineDownloadManager.resolveOfflineAwareChannel(
                        context = context,
                        channel = instantPlayable,
                        downloads = downloads
                    )
                    handleChannelSelection(resolved)
                } else {
                    tvDirectPlayScope.launch {
                        val (hydrated, hydratedEpisodes) = MediaContentRepository.hydrateHongniuDetailIfNeeded(media)
                        val seriesEps = hydratedEpisodes.ifEmpty {
                            if (hydrated.isSeries) {
                                MediaContentRepository.getEpisodesForSeries(hydrated.id)
                            } else {
                                emptyList()
                            }
                        }
                        val rawPlayable = seriesEps.firstOrNull()?.toPlayableChannel(hydrated.title)
                            ?: hydrated.toPlayableChannel()
                        if (rawPlayable.streamUrl.isBlank()) {
                            neliViewModel.openMediaDetails(hydrated.id)
                            return@launch
                        }
                        val resolved = OfflineDownloadManager.resolveOfflineAwareChannel(
                            context = context,
                            channel = rawPlayable,
                            downloads = downloads
                        )
                        handleChannelSelection(resolved)
                    }
                }
            }
        } else if (media.isVerticalShortDrama || media.isShortDrama) {
            // Pre-Update #6: Short Dramas bypass MediaDetailScreen and start direct vertical playback when stream exists
            val existingEpisodes = MediaContentRepository.getEpisodesForSeries(media.id)
            val immediateChannel = existingEpisodes.firstOrNull()?.toPlayableChannel(media.title)
                ?: media.toPlayableChannel()
            if (immediateChannel.streamUrl.isNotBlank()) {
                val resolved = OfflineDownloadManager.resolveOfflineAwareChannel(
                    context = context,
                    channel = immediateChannel,
                    downloads = downloads
                )
                neliViewModel.markPlaybackOriginatedFromDetails(false)
                onChannelSelected(resolved)
            } else {
                tvDirectPlayScope.launch {
                    val (hydrated, hydratedEpisodes) = MediaContentRepository.hydrateHongniuDetailIfNeeded(media)
                    val ep = hydratedEpisodes.firstOrNull()?.toPlayableChannel(hydrated.title)
                        ?: hydrated.toPlayableChannel()
                    if (ep.streamUrl.isBlank()) {
                        neliViewModel.openMediaDetails(hydrated.id)
                        return@launch
                    }
                    val resolved = OfflineDownloadManager.resolveOfflineAwareChannel(
                        context = context,
                        channel = ep,
                        downloads = downloads
                    )
                    neliViewModel.markPlaybackOriginatedFromDetails(false)
                    onChannelSelected(resolved)
                }
            }
        } else {
            // Pre-Update #4: Movies & Series on mobile always open MediaDetailScreen first
            neliViewModel.openMediaDetails(media.id)
        }
    }

    val openMediaSafely: (MediaContent) -> Unit = { rawMedia ->
        val isMidnightItem = MediaContentRepository.isMidnightMedia(rawMedia)
        val isUnlocked = com.example.security.NeliMidnightSecurityManager.checkAndRefreshSession(context)
        if (!isTvDevice && isMidnightItem && !isUnlocked) {
            if (NeliThemeManager.isFamilyModeEnabled) {
                android.widget.Toast.makeText(
                    context,
                    "Family Mode is ON. Disable Family Mode in Settings to access 18+ Midnight titles.",
                    android.widget.Toast.LENGTH_SHORT
                ).show()
            } else if (com.example.security.NeliMidnightSecurityManager.prefersSystemDeviceAuth(context)) {
                val hostActivity = com.example.data.AuthenticationRepository.findActivity(context)
                    as? androidx.fragment.app.FragmentActivity
                if (hostActivity != null) {
                    com.example.security.NeliBiometricAuthManager.authenticate(
                        activity = hostActivity,
                        title = "Unlock Midnight (18+)",
                        subtitle = "Verify identity to open ${rawMedia.title}",
                        callback = object : com.example.security.NeliBiometricAuthManager.BiometricCallback {
                            override fun onAuthenticationSuccess() {
                                com.example.security.NeliMidnightSecurityManager.unlockMidnight(context)
                                openMediaUnchecked(rawMedia)
                            }
                            override fun onAuthenticationError(errorCode: Int, errString: String) {
                                android.widget.Toast.makeText(context, errString, android.widget.Toast.LENGTH_SHORT).show()
                            }
                            override fun onAuthenticationFailed() {}
                        }
                    )
                } else {
                    pendingLockedMidnightMedia = rawMedia
                    midnightPinInput = ""
                    midnightPinError = null
                }
            } else {
                pendingLockedMidnightMedia = rawMedia
                midnightPinInput = ""
                midnightPinError = null
            }
        } else {
            if (isMidnightItem) {
                com.example.security.NeliMidnightSecurityManager.recordMidnightActivity(context)
            }
            openMediaUnchecked(rawMedia)
        }
    }

    val lockedMidnightCandidate = pendingLockedMidnightMedia
    if (lockedMidnightCandidate != null) {
        val hasPin = remember(lockedMidnightCandidate.id) {
            com.example.security.NeliMidnightSecurityManager.hasCustomPinConfigured(context)
        }
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { pendingLockedMidnightMedia = null },
            containerColor = Color(0xFF0E162C),
            titleContentColor = Color.White,
            textContentColor = Color(0xFFCBD5E1),
            shape = RoundedCornerShape(20.dp),
            title = {
                Text(
                    text = if (hasPin) "Midnight 18+ Verification" else "Confirm 18+ Midnight Access",
                    fontWeight = FontWeight.ExtraBold,
                    color = Color.White
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = if (hasPin) {
                            "Enter your Midnight PIN to open \"${lockedMidnightCandidate.title}\"."
                        } else {
                            "\"${lockedMidnightCandidate.title}\" is 18+ Midnight content. Confirm you are 18+ or set a Midnight PIN in Me > Settings."
                        },
                        fontSize = 13.sp,
                        color = Color(0xFFCBD5E1)
                    )
                    if (hasPin) {
                        androidx.compose.material3.OutlinedTextField(
                            value = midnightPinInput,
                            onValueChange = { raw ->
                                midnightPinInput = raw.filter { it.isDigit() }.take(8)
                                midnightPinError = null
                            },
                            label = { Text("Midnight PIN") },
                            singleLine = true,
                            visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("search_midnight_pin_input")
                        )
                    }
                    midnightPinError?.let { err ->
                        Text(
                            text = err,
                            color = Color(0xFFFB7185),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            },
            confirmButton = {
                androidx.compose.material3.Button(
                    onClick = {
                        if (hasPin) {
                            val res = com.example.security.NeliMidnightSecurityManager.verifyCustomPinWithLockout(
                                context = context,
                                pin = midnightPinInput
                            )
                            if (res.success) {
                                val target = lockedMidnightCandidate
                                pendingLockedMidnightMedia = null
                                openMediaUnchecked(target)
                            } else {
                                midnightPinError = res.message
                            }
                        } else {
                            com.example.security.NeliMidnightSecurityManager.setAgeVerified(context, true)
                            com.example.security.NeliMidnightSecurityManager.unlockMidnight(context)
                            val target = lockedMidnightCandidate
                            pendingLockedMidnightMedia = null
                            openMediaUnchecked(target)
                        }
                    },
                    modifier = Modifier.testTag("search_midnight_unlock_confirm_btn")
                ) {
                    Text(if (hasPin) "Unlock" else "I am 18+ • Open", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(
                    onClick = { pendingLockedMidnightMedia = null }
                ) {
                    Text("Cancel", color = Color(0xFF94A3B8))
                }
            }
        )
    }

    // Offline → ALWAYS open Downloads immediately, and poll every 2s while offline so turning Wi-Fi/Data ON is detected immediately on all devices
    LaunchedEffect(isOfflineMode) {
        if (isOfflineMode) {
            isSearchOpen = false
            neliViewModel.closeGenrePage()
            val curSelectedId = neliViewModel.selectedMediaId.value
            val watchingDownloadedItem = curSelectedId != null && downloadedIds.contains(curSelectedId)
            if (!watchingDownloadedItem) {
                neliViewModel.navigateBackFromMediaDetails()
                activeLibrarySection = LibrarySectionTab.DOWNLOADS
                neliViewModel.selectTab(BottomNavTab.LIBRARY)
            }
            while (isOfflineMode) {
                delay(2_000L)
                neliViewModel.refreshConnectivityState()
            }
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                neliViewModel.refreshConnectivityState()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    var stickySelectedMedia by remember { mutableStateOf<MediaContent?>(null) }
    val selectedMedia = remember(selectedMediaId, mediaCatalog, stickySelectedMedia) {
        val id = selectedMediaId ?: return@remember null
        val found = mediaCatalog.find { it.id == id } ?: MediaContentRepository.getMediaById(id)
        if (found != null) {
            found
        } else {
            stickySelectedMedia?.takeIf { it.id == id }
        }
    }
    LaunchedEffect(selectedMediaId, selectedMedia) {
        if (selectedMediaId == null) {
            stickySelectedMedia = null
        } else if (selectedMedia != null) {
            stickySelectedMedia = selectedMedia
        }
    }

    LaunchedEffect(Unit) {
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            neliViewModel.refreshConnectivityState()
            NeliSubscriptionManager.initialize(context)
            NeliAdminManager.initialize(context)
        }
    }

    var showPremiumPage by remember { mutableStateOf(initialShowPremium && !isTvDevice) }

    LaunchedEffect(initialShowPremium, isTvDevice) {
        if (initialShowPremium && !isTvDevice) {
            showPremiumPage = true
            isSearchOpen = false
            onConsumeInitialShowPremium()
        } else if (isTvDevice && showPremiumPage) {
            showPremiumPage = false
            onConsumeInitialShowPremium()
        }
    }

    // Sync active VIP subscription from Supabase across all devices on launch/account change (strictly off Main Thread)
    LaunchedEffect(subState.phoneNumber, currentUser?.email) {
        delay(1_500L)
        withContext(Dispatchers.IO) {
            if (NeliSubscriptionManager.isNumberManuallyRemoved(context)) return@withContext
            val savedPhone = subState.phoneNumber.trim()
            val userEmail = currentUser?.email?.trim().orEmpty()
            val record = when {
                savedPhone.isNotBlank() && com.example.data.HarakaPayRepository.isValidTzPhoneNumber(
                    com.example.data.HarakaPayRepository.normalizeTzPhoneNumber(savedPhone)
                ) -> com.example.data.NeliSupabaseSyncManager.querySubscriptionByPhone(savedPhone).getOrNull()
                userEmail.isNotBlank() -> com.example.data.NeliSupabaseSyncManager.querySubscriptionByEmail(userEmail).getOrNull()
                else -> null
            }
            if (record != null && record.isActive) {
                NeliSubscriptionManager.activateVerifiedSubscriptionFromSupabase(
                    context = context,
                    record = record
                )
            }
        }
    }

    // Smooth 3-Step In-Place VIP Payment Popup (Mobile/Tablet only — Smart TV is 100% free)
    val lockedPrompt = lockedChannelToPrompt
    if (lockedPrompt != null && !isTvDevice) {
        com.example.ui.components.LockedChannelQuickPayPopup(
            channel = lockedPrompt,
            currentUser = currentUser,
            onDismiss = {
                lockedChannelToPrompt = null
                pendingUnlockedChannelAfterPayment = null
            },
            onPaymentUnlockedChannel = { unlockedChannel ->
                lockedChannelToPrompt = null
                pendingUnlockedChannelAfterPayment = null
                isSearchOpen = false
                searchQuery = ""
                onChannelSelected(unlockedChannel)
            }
        )
    }

    if (showCastDialog) {
        NeliCastModalSheet(
            availableChannels = liveChannels.ifEmpty { ChannelRepository.getPrioritizedAllChannels() },
            currentUser = currentUser,
            onDismiss = { showCastDialog = false },
            onGoToPremium = {
                showCastDialog = false
                isSearchOpen = false
                if (!isTvDevice) {
                    showPremiumPage = true
                }
            },
            onSelectChannelToWatchAndCast = { selectedCh ->
                onChannelSelected(selectedCh)
            }
        )
    }

    val genreToShow = activeGenrePage
    val isFullScreenOverlayOpen = (showPremiumPage && !isTvDevice) || selectedMedia != null || genreToShow != null
    val isHomeTabVisible = !isTvDevice && !isFullScreenOverlayOpen && !isSearchOpen && selectedTab == BottomNavTab.HOME
    val isLiveTvTabVisible = !isTvDevice && !isFullScreenOverlayOpen && !isSearchOpen && selectedTab == BottomNavTab.LIVE_TV
    val isDiscoveryTabVisible = !isTvDevice && !isFullScreenOverlayOpen && !isSearchOpen && selectedTab == BottomNavTab.DISCOVERY
    val isLibraryTabVisible = !isTvDevice && !isFullScreenOverlayOpen && !isSearchOpen && selectedTab == BottomNavTab.LIBRARY
    val isAccountTabVisible = !isTvDevice && !isFullScreenOverlayOpen && !isSearchOpen && selectedTab == BottomNavTab.ACCOUNT

    // Lazy-mount each primary tab on first visit and keep it alive (unplaced when hidden) so
    // switching between Home, Live TV, Discovery, Library, Me, Movie Details & Genre NEVER reloads!
    var visitedTabs by remember { mutableStateOf(setOf(BottomNavTab.HOME)) }
    val mountedTabs = remember(visitedTabs, selectedTab) { visitedTabs + selectedTab }
    LaunchedEffect(selectedTab) {
        if (selectedTab !in visitedTabs) {
            visitedTabs = visitedTabs + selectedTab
        }
    }

    // Handle back button:
    // - From Premium -> return to Home
    // - From MediaDetailScreen -> return to Genre screen or previous tab
    // - From Genre Screen -> return to previous tab
    // - From open search or non-Home tab -> return to Homepage
    BackHandler(enabled = (showPremiumPage && !isTvDevice) || selectedMedia != null || activeGenrePage != null || isSearchOpen || selectedTab != BottomNavTab.HOME) {
        if (showPremiumPage && !isTvDevice) {
            showPremiumPage = false
            isSearchOpen = false
            neliViewModel.selectTab(BottomNavTab.HOME)
        } else if (selectedMedia != null) {
            // Pop Details state FIRST on frame 0 for instantaneous Back return, then release inline player asynchronously
            neliViewModel.navigateBackFromMediaDetails()
            onReleaseInlinePlayer?.invoke()
        } else if (activeGenrePage != null) {
            neliViewModel.closeGenrePage()
        } else if (isSearchOpen) {
            isSearchOpen = false
            searchQuery = ""
        } else {
            neliViewModel.selectTab(BottomNavTab.HOME)
        }
    }

    val resumeContinueWatchingEntry: (com.example.data.ContinueWatchingEntry) -> Unit = { entry ->
        val matchedMedia = MediaContentRepository.getMediaById(entry.id)
            ?: entry.seriesId.takeIf { it.isNotBlank() }?.let { MediaContentRepository.getMediaById(it) }
        if (matchedMedia != null && matchedMedia.streamUrl.isNotBlank() && !entry.isSeries) {
            val playable = OfflineDownloadManager.resolveOfflineAwareChannel(
                context = context,
                channel = matchedMedia.toPlayableChannel(),
                downloads = downloads
            )
            handleChannelSelection(playable)
        } else if (entry.streamUrl.isNotBlank()) {
            handleChannelSelection(
                LiveChannel(
                    id = entry.id,
                    name = entry.title,
                    description = entry.lastLineLabel,
                    streamUrl = entry.streamUrl,
                    streamFormat = if (entry.streamUrl.contains(".m3u8", true)) "hls" else "mp4",
                    thumbnailUrl = entry.posterUrl,
                    categories = listOf(if (entry.isSeries) "series" else "movies"),
                    isLiveBroadcast = entry.isLiveBroadcast,
                    seriesId = entry.seriesId,
                    episodeId = if (entry.isSeries) entry.id else ""
                )
            )
        } else if (matchedMedia != null) {
            openMediaSafely(matchedMedia)
        } else if (entry.isLiveBroadcast) {
            ChannelRepository.getChannelById(entry.id)?.let { handleChannelSelection(it) }
        }
    }

    var activeStandaloneMatch by remember {
        mutableStateOf<com.example.data.LiveMatchScheduleItem?>(null)
    }
    var activeSportsTeam by remember {
        mutableStateOf<com.example.data.TeamProfileRequest?>(null)
    }
    var activeSportsPlayer by remember {
        mutableStateOf<com.example.data.PlayerProfileRequest?>(null)
    }
    val allScheduledMatches by com.example.data.NeliMatchAlertsManager.allParsedMatches.collectAsState()

    val homeTabUiScope = androidx.compose.runtime.rememberCoroutineScope()
    // Freeze rapidly changing catalogs for hidden tabs so background first-install sync ONLY updates
    // the tab currently on screen (0ms hidden recomposition cost, instant catch-up on tab tap!).
    val homeMediaCatalog = rememberFrozenWhileHidden(isHomeTabVisible, mediaCatalog)
    val liveTabChannels = rememberFrozenWhileHidden(isLiveTvTabVisible, liveChannels)
    val liveTabMediaCatalog = rememberFrozenWhileHidden(isLiveTvTabVisible, mediaCatalog)
    val discoveryMediaCatalog = rememberFrozenWhileHidden(isDiscoveryTabVisible, mediaCatalog)
    val discoveryLiveChannels = rememberFrozenWhileHidden(isDiscoveryTabVisible, liveChannels)
    val libraryMediaCatalog = rememberFrozenWhileHidden(isLibraryTabVisible, mediaCatalog)
    val libraryDownloads = rememberFrozenWhileHidden(isLibraryTabVisible, downloads)

    val handleBottomTabSelected: (BottomNavTab) -> Unit = { tab ->
        if (!isSearchOpen && selectedTab == tab) {
            // YouTube-style effortless re-tap: smoothly scroll the active tab back to top
            homeTabUiScope.launch {
                when (tab) {
                    BottomNavTab.HOME -> {
                        if (homeTopTab != "Trending") {
                            neliViewModel.selectHomeTopTab("Trending")
                        }
                        runCatching { neliViewModel.homeMoviesListState.animateScrollToItem(0) }
                    }
                    BottomNavTab.LIVE_TV -> runCatching { neliViewModel.homeLiveTvListState.animateScrollToItem(0) }
                    BottomNavTab.DISCOVERY -> runCatching { neliViewModel.discoveryExploreListState.animateScrollToItem(0) }
                    BottomNavTab.LIBRARY -> runCatching { neliViewModel.libraryDownloadsListState.animateScrollToItem(0) }
                    BottomNavTab.ACCOUNT -> Unit
                }
            }
        } else {
            isSearchOpen = false
            neliViewModel.selectTab(tab)
        }
    }

    val mainTabsContent: @Composable () -> Unit = {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight()
        ) {
            // 1. HOME tab — permanently mounted from launch for 0ms instant return from every page
            PersistentTabSlot(visible = isHomeTabVisible) {
                NeliplayMovieHomeTab(
                    mediaCatalog = homeMediaCatalog,
                    watchlistIds = watchlistIds,
                    isRefreshing = isRefreshingDiscovery,
                    isTvDevice = isTvDevice,
                    isScreenActive = isHomeTabVisible,
                    adminSmsMessage = adminSmsMessage,
                    homeListState = neliViewModel.homeMoviesListState,
                    externalSelectedTopTab = homeTopTab,
                    onExternalSelectTopTab = { neliViewModel.selectHomeTopTab(it) },
                    selectedLanguageFilter = selectedLanguageFilter,
                    onLanguageFilterSelected = { neliViewModel.selectLanguageFilter(it) },
                    onRefresh = { neliViewModel.refreshDiscoveryCatalog(forceNetworkSync = true) },
                    onMediaSelected = { media ->
                        openMediaSafely(media)
                    },
                    onPlayMedia = { media ->
                        if (!media.hasPlayableStream || media.isSeries) {
                            openMediaSafely(media)
                        } else {
                            val playable = OfflineDownloadManager.resolveOfflineAwareChannel(
                                context = context,
                                channel = media.toPlayableChannel(),
                                downloads = downloads
                            )
                            handleChannelSelection(playable)
                        }
                    },
                    onToggleWatchlist = { media ->
                        neliViewModel.toggleWatchlist(media)
                    },
                    onResumeContinueWatching = resumeContinueWatchingEntry,
                    onOpenSearchDiscovery = {
                        isSearchOpen = false
                        neliViewModel.selectTab(BottomNavTab.DISCOVERY)
                    },
                    onOpenLiveTv = {
                        isSearchOpen = false
                        neliViewModel.selectTab(BottomNavTab.LIVE_TV)
                    },
                    onChannelSelected = { ch -> handleChannelSelection(ch) },
                    onOpenStandaloneMatch = { match ->
                        activeSportsPlayer = null
                        activeSportsTeam = null
                        activeStandaloneMatch = match
                    },
                    onOpenTeamProfile = { teamReq ->
                        activeSportsPlayer = null
                        activeSportsTeam = teamReq
                    },
                    onOpenLibrary = {
                        activeLibrarySection = LibrarySectionTab.WATCHED
                        isSearchOpen = false
                        neliViewModel.selectTab(BottomNavTab.LIBRARY)
                    },
                    onOpenGenre = { genre ->
                        isSearchOpen = false
                        neliViewModel.openGenrePage(genre)
                    }
                )
            }

            // 2. LIVE TV tab — lazy-mounted on first visit & kept alive so switching back NEVER reloads
            if (BottomNavTab.LIVE_TV in mountedTabs) {
                PersistentTabSlot(visible = isLiveTvTabVisible) {
                    LiveTvHomeTab(
                        liveChannels = liveTabChannels,
                        mediaCatalog = liveTabMediaCatalog,
                        selectedCategory = selectedLiveCategory,
                        listState = neliViewModel.homeLiveTvListState,
                        isOfflineMode = isOfflineMode,
                        isRefreshing = isRefreshingLiveTv,
                        isTvDevice = isTvDevice,
                        isScreenActive = isLiveTvTabVisible,
                        isPremiumActive = isPremiumActive,
                        lockedChannelIds = lockedChannelIds,
                        lockAllForFree = lockAllForFree,
                        isCastActive = isCastActive,
                        onCastClick = { showCastDialog = true },
                        onSearchClick = {
                            isSearchOpen = false
                            neliViewModel.selectTab(BottomNavTab.DISCOVERY)
                        },
                        onOpenDiscovery = {
                            isSearchOpen = false
                            neliViewModel.selectTab(BottomNavTab.DISCOVERY)
                        },
                        onMediaSelected = { media ->
                            openMediaSafely(media)
                        },
                        onRefresh = { neliViewModel.refreshLiveTvFeed() },
                        onOpenDownloads = {
                            activeLibrarySection = LibrarySectionTab.DOWNLOADS
                            neliViewModel.selectTab(BottomNavTab.LIBRARY)
                        },
                        onCategorySelected = { neliViewModel.selectLiveCategory(it) },
                        onChannelSelected = { ch -> handleChannelSelection(ch) },
                        adminSmsMessage = adminSmsMessage,
                        adminBannerPlacement = adminBannerPlacement
                    )
                }
            }

            // 3. DISCOVERY / SEARCH tab — lazy-mounted & kept alive so explore grid never reloads
            if (BottomNavTab.DISCOVERY in mountedTabs) {
                PersistentTabSlot(visible = isDiscoveryTabVisible) {
                    NeliplayInstagramDiscoveryScreen(
                        mediaCatalog = discoveryMediaCatalog,
                        liveChannels = discoveryLiveChannels,
                        catalogRotationSeed = catalogRotationSeed,
                        isRefreshing = isRefreshingDiscovery,
                        isTvDevice = isTvDevice,
                        exploreListState = neliViewModel.discoveryExploreListState,
                        searchListState = neliViewModel.discoverySearchListState,
                        externalQuery = discoverySearchQuery,
                        onExternalQueryChange = { neliViewModel.updateDiscoverySearchQuery(it) },
                        onRefreshDiscovery = { neliViewModel.refreshDiscoveryCatalog(forceNetworkSync = true) },
                        onShuffleExplore = { neliViewModel.rotateDiscoveryMovies() },
                        onMediaSelected = { media ->
                            openMediaSafely(media)
                        },
                        onChannelSelected = { ch -> handleChannelSelection(ch) },
                        onOpenGenre = { genre ->
                            neliViewModel.openGenrePage(genre)
                        },
                        onOpenStandaloneMatch = { matchItem ->
                            activeStandaloneMatch = matchItem
                        },
                        onOpenTeamProfile = { teamReq ->
                            activeSportsPlayer = null
                            activeSportsTeam = teamReq
                        },
                        onOpenPlayerProfile = { playerReq ->
                            activeSportsPlayer = playerReq
                        },
                        networkRestoredTick = networkRestoredTick
                    )
                }
            }

            // 4. LIBRARY tab — lazy-mounted & kept alive
            if (BottomNavTab.LIBRARY in mountedTabs) {
                val openedDownloadSeriesFolderKey by neliViewModel.openedDownloadSeriesFolderKey.collectAsState()
                PersistentTabSlot(visible = isLibraryTabVisible) {
                    NeliplayLibraryScreen(
                        selectedSection = activeLibrarySection,
                        onSelectSection = { activeLibrarySection = it },
                        downloads = libraryDownloads,
                        downloadProgress = downloadProgress,
                        downloadedIds = downloadedIds,
                        downloadingIds = downloadingIds,
                        watchlist = watchlist,
                        mediaCatalog = libraryMediaCatalog,
                        isOfflineMode = isOfflineMode,
                        isTvDevice = isTvDevice,
                        downloadBannerMessage = downloadBannerMessage,
                        openedSeriesFolderKey = openedDownloadSeriesFolderKey,
                        onOpenedSeriesFolderKeyChange = { neliViewModel.setOpenedDownloadSeriesFolderKey(it) },
                        onDismissBanner = { neliViewModel.dismissDownloadBanner() },
                        onStartQuickDownload = { media ->
                            if (media.isDownloadPermitted) {
                                pendingQuickDownloadMedia = media
                            } else {
                                openMediaSafely(media)
                            }
                        },
                        onPauseDownload = { id -> neliViewModel.pauseDownload(id) },
                        onRetryDownload = { item -> neliViewModel.retryDownload(item) },
                        onCancelDownload = { id -> neliViewModel.cancelDownload(id) },
                        onPlayDownloaded = { entity ->
                            val resolvedPath = OfflineDownloadManager.resolvePlayableUriForDownloadedEntity(
                                context = context,
                                entity = entity
                            )
                            onChannelSelected(
                                LiveChannel(
                                    id = "dl_${entity.id}",
                                    name = entity.title,
                                    description = "${entity.genre} • ${entity.duration} • Offline In-App Playback",
                                    streamUrl = resolvedPath,
                                    streamFormat = if (resolvedPath.endsWith(".m3u8", true)) "hls" else "mp4",
                                    thumbnailUrl = entity.posterUrl,
                                    categories = listOf(entity.genre.lowercase()),
                                    isLiveBroadcast = false
                                )
                            )
                        },
                        onPlayQuickMediaOffline = { media ->
                            if (media.id in downloadedIds) {
                                val playable = OfflineDownloadManager.resolveOfflineAwareChannel(
                                    context = context,
                                    channel = media.toPlayableChannel(),
                                    downloads = downloads
                                )
                                onChannelSelected(playable)
                            } else if (!media.hasPlayableStream) {
                                openMediaSafely(media)
                            } else {
                                val playable = OfflineDownloadManager.resolveOfflineAwareChannel(
                                    context = context,
                                    channel = media.toPlayableChannel(),
                                    downloads = downloads
                                )
                                handleChannelSelection(playable)
                            }
                        },
                        onDeleteDownload = { id -> neliViewModel.deleteDownload(id) },
                        onResumeContinueWatching = resumeContinueWatchingEntry,
                        onOpenWatchlistItem = { wItem ->
                            val existingChannel = ChannelRepository.getChannelById(wItem.id)
                            if (existingChannel != null) {
                                handleChannelSelection(existingChannel)
                            } else {
                                val existingMedia = MediaContentRepository.getMediaById(wItem.id)
                                if (existingMedia != null) {
                                    neliViewModel.openMediaDetails(existingMedia.id)
                                }
                            }
                        },
                        onRemoveWatchlistItem = { wItem ->
                            neliViewModel.removeWatchlistById(wItem.id)
                        },
                        onOpenMediaDetails = { media ->
                            openMediaSafely(media)
                        },
                        onExploreMovies = {
                            isSearchOpen = false
                            neliViewModel.selectTab(BottomNavTab.DISCOVERY)
                        },
                        onPickLocalVideos = {
                            runCatching {
                                localVideoPickerLauncher.launch(arrayOf("video/*"))
                            }
                        },
                        onRetryOnline = {
                            neliViewModel.refreshConnectivityState()
                        },
                        downloadsListState = neliViewModel.libraryDownloadsListState
                    )

                    val quickMedia = pendingQuickDownloadMedia
                    if (quickMedia != null) {
                        DownloadQualityDialog(
                            title = quickMedia.title,
                            isEpisode = false,
                            selectedQuality = quickDownloadSelectedQuality,
                            onSelectQuality = { quickDownloadSelectedQuality = it },
                            onConfirmDownload = { chosenQuality ->
                                pendingQuickDownloadMedia = null
                                com.example.ads.NeliAdManager.requestDownloadWithQuotaGate(
                                    context = context,
                                    contentTitle = quickMedia.title,
                                    isSeries = quickMedia.isSeries
                                ) {
                                    neliViewModel.addDownload(quickMedia, chosenQuality)
                                }
                            },
                            onDismiss = { pendingQuickDownloadMedia = null }
                        )
                    }
                }
            }

            // 5. ACCOUNT / ME tab — lazy-mounted & kept alive
            if (BottomNavTab.ACCOUNT in mountedTabs) {
                PersistentTabSlot(visible = isAccountTabVisible) {
                    val hostActivity = remember(context) {
                        com.example.data.AuthenticationRepository.findActivity(context)
                    }
                    val googleFallbackMessage by neliViewModel.googleFallbackMessage.collectAsState()
                    val showGoogleSignInSheet by neliViewModel.showGoogleSignInSheet.collectAsState()
                    val savedGoogleAccounts by neliViewModel.savedGoogleAccounts.collectAsState()
                    AccountTabContent(
                        currentUser = currentUser,
                        authError = authError,
                        googleFallbackMessage = googleFallbackMessage,
                        isAuthLoading = isAuthLoading,
                        showGoogleSignInSheet = showGoogleSignInSheet,
                        savedGoogleAccounts = savedGoogleAccounts,
                        firebaseConfig = firebaseConfig,
                        watchlist = watchlist,
                        downloadsCount = downloads.count { it.downloadStatus == "COMPLETED" },
                        onSignInWithGoogle = {
                            neliViewModel.signInWithGoogle(hostActivity ?: context)
                        },
                        onChooseGoogleAccount = {
                            neliViewModel.chooseGoogleAccount(hostActivity ?: context)
                        },
                        onCompleteGoogleSignIn = { emailArg, displayNameArg ->
                            neliViewModel.completeGoogleSignIn(emailArg, displayNameArg, hostActivity ?: context)
                        },
                        onDismissGoogleSignInSheet = {
                            neliViewModel.dismissGoogleSignInSheet()
                        },
                        onSignUp = { realNameArg, emailArg, passwordArg ->
                            neliViewModel.signUpUser(realNameArg, emailArg, passwordArg)
                        },
                        onSignIn = { emailArg, passwordArg ->
                            neliViewModel.signInUser(emailArg, passwordArg)
                        },
                        onSignInAsGuest = { guestNameArg ->
                            neliViewModel.signInAsGuest(guestNameArg)
                        },
                        onSignInWithPhone = { phoneArg, realNameArg, passwordArg ->
                            neliViewModel.signInWithPhone(phoneArg, realNameArg, passwordArg)
                        },
                        onSignInWithPhoneCredentials = { phoneOrUsernameArg, passwordArg ->
                            neliViewModel.signInWithPhoneCredentials(phoneOrUsernameArg, passwordArg)
                        },
                        onSignUpWithPhone = { usernameArg, phoneArg, passwordArg ->
                            neliViewModel.signUpWithPhone(usernameArg, phoneArg, passwordArg)
                        },
                        onSignOut = {
                            neliViewModel.signOutUser()
                        },
                        onClearAuthError = {
                            neliViewModel.clearAuthError()
                        },
                        onUpdateNetworkPreferences = { mode, allowMobile ->
                            neliViewModel.updateNetworkPreferences(mode, allowMobile)
                        },
                        onPlayWatchlistItem = { wItem ->
                            val existingChannel = ChannelRepository.getChannelById(wItem.id)
                            if (existingChannel != null) {
                                handleChannelSelection(existingChannel)
                            } else {
                                val existingMedia = MediaContentRepository.getMediaById(wItem.id)
                                if (existingMedia != null) {
                                    openMediaSafely(existingMedia)
                                }
                            }
                        },
                        onResumeContinueWatching = resumeContinueWatchingEntry,
                        usernameUpdateMessage = usernameUpdateMessage,
                        onUpdateUsername = { newUsername ->
                            neliViewModel.updateUsername(newUsername)
                        },
                        onClearUsernameUpdateMessage = {
                            neliViewModel.clearUsernameUpdateMessage()
                        },
                        onOpenNeliAi = onOpenNeliAi,
                        onOpenLibrarySection = { targetSection ->
                            activeLibrarySection = targetSection
                            neliViewModel.selectTab(BottomNavTab.LIBRARY)
                        },
                        onOpenPremium = {
                            showPremiumPage = true
                        }
                    )
                }
            }

            if (isSearchOpen) {
                SearchTabContent(
                    searchQuery = searchQuery,
                    onSearchQueryChange = { searchQuery = it },
                    selectedCategory = selectedSearchCategory,
                    onCategorySelected = { selectedSearchCategory = it },
                    mediaList = mediaCatalog,
                    episodesList = episodesCatalog,
                    liveChannels = liveChannels,
                    onMediaSelected = { media ->
                        // Keep Search open in the backstack so pressing Back returns cleanly to Search results
                        openMediaSafely(media)
                    },
                    onChannelSelected = { ch ->
                        handleChannelSelection(ch)
                    }
                )
            }
        }
    }

    if (isTvDevice) {
        // Dedicated 3-Page Android TV Root (HOME, SEARCH, PLAYER — YouTube TV style, zero ads, zero login)
        NeliTvAppRoot(
            channels = liveChannels,
            mediaCatalog = mediaCatalog,
            isOfflineMode = isOfflineMode,
            networkRestoredTick = networkRestoredTick,
            externalSearchTick = externalTvVoiceSearchTick,
            onRetryConnectivity = { neliViewModel.refreshConnectivityState() },
            modifier = modifier.testTag("home_screen_tv")
        )
    } else {
        // Mobile & Adaptive Tablet Layout:
        // - Tablets (>= 600.dp): Ergonomic left Navigation Rail (compact 84.dp on Medium, 208.dp sidebar on Expanded)
        // - Phones (< 600.dp): Auto-hiding bottom navigation bar (hides on scroll down, reveals smoothly on scroll up)
        val showStandaloneTopBar = isSearchOpen
        var isBottomBarVisible by remember { mutableStateOf(true) }
        LaunchedEffect(selectedTab, isSearchOpen) {
            isBottomBarVisible = true
        }
        val bottomBarScrollConnection = remember {
            object : NestedScrollConnection {
                private var scrollDeltaAccumulator = 0f

                override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                    val dy = available.y
                    if (dy != 0f) {
                        // Reset accumulator when scroll direction flips so reveal/hide responds immediately
                        if ((dy > 0f && scrollDeltaAccumulator < 0f) || (dy < 0f && scrollDeltaAccumulator > 0f)) {
                            scrollDeltaAccumulator = 0f
                        }
                        scrollDeltaAccumulator += dy
                        if (scrollDeltaAccumulator <= -28f && isBottomBarVisible) {
                            // User scrolled down -> hide bottom menu for immersive viewing
                            isBottomBarVisible = false
                            scrollDeltaAccumulator = 0f
                        } else if (scrollDeltaAccumulator >= 16f && !isBottomBarVisible) {
                            // User started scrolling up -> immediately reveal bottom menu
                            isBottomBarVisible = true
                            scrollDeltaAccumulator = 0f
                        }
                    }
                    return Offset.Zero
                }
            }
        }

        Box(modifier = modifier.fillMaxSize()) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .background(NeliBackground)
                .layout { measurable, constraints ->
                    // Skip measuring hidden Home completely while full-screen overlay is active (0ms hidden cost)
                    if (isFullScreenOverlayOpen) {
                        layout(0, 0) {}
                    } else {
                        val placeable = measurable.measure(constraints)
                        layout(placeable.width, placeable.height) {
                            placeable.place(0, 0)
                        }
                    }
                }
                .testTag("home_screen")
        ) {
            val isTabletDeviceLayout = maxWidth >= 600.dp || (maxHeight >= 600.dp && minOf(maxWidth, maxHeight) >= 580.dp)
            val isLandscapeLayout = maxWidth > maxHeight
            val useTabletSideRail = isTabletDeviceLayout && isLandscapeLayout
            val useTabletFloatingBottomNav = isTabletDeviceLayout && !isLandscapeLayout
            val isExpandedTablet = maxWidth >= 960.dp

            if (useTabletSideRail) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("home_screen_tablet_layout")
                ) {
                    NeliTabletNavigationRail(
                        selectedTab = selectedTab,
                        onTabSelected = handleBottomTabSelected,
                        activeDownloadCount = downloadingIds.size,
                        isExpanded = isExpandedTablet
                    )

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                    ) {
                        if (showStandaloneTopBar) {
                            TopNavBar(
                                searchQuery = searchQuery,
                                onSearchQueryChange = { query ->
                                    searchQuery = query
                                    if (!isSearchOpen) {
                                        isSearchOpen = true
                                    }
                                },
                                isSearchOpen = isSearchOpen,
                                onToggleSearch = {
                                    if (isSearchOpen) {
                                        isSearchOpen = false
                                        searchQuery = ""
                                    } else {
                                        isSearchOpen = true
                                    }
                                },
                                activeTabLabel = selectedTab.label,
                                isOfflineMode = isOfflineMode,
                                onOfflineClick = {
                                    isSearchOpen = false
                                    activeLibrarySection = LibrarySectionTab.DOWNLOADS
                                    neliViewModel.selectTab(BottomNavTab.LIBRARY)
                                },
                                onBrandClick = {
                                    isSearchOpen = false
                                    searchQuery = ""
                                    neliViewModel.selectTab(BottomNavTab.HOME)
                                },
                                onPremiumClick = {
                                    isSearchOpen = false
                                    searchQuery = ""
                                    showPremiumPage = true
                                },
                                isActiveMember = isPremiumActive,
                                onOpenNeliAi = onOpenNeliAi,
                                isCastActive = isCastActive,
                                onCastClick = { showCastDialog = true },
                                adminSmsMessage = adminSmsMessage
                            )
                        }

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                        ) {
                            mainTabsContent()
                        }
                    }
                }
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .nestedScroll(bottomBarScrollConnection)
                        .testTag(if (useTabletFloatingBottomNav) "home_screen_tablet_portrait_layout" else "home_screen_phone_layout")
                ) {
                    Column(
                        modifier = Modifier.fillMaxSize()
                    ) {
                        if (showStandaloneTopBar) {
                            TopNavBar(
                                searchQuery = searchQuery,
                                onSearchQueryChange = { query ->
                                    searchQuery = query
                                    if (!isSearchOpen) {
                                        isSearchOpen = true
                                    }
                                },
                                isSearchOpen = isSearchOpen,
                                onToggleSearch = {
                                    if (isSearchOpen) {
                                        isSearchOpen = false
                                        searchQuery = ""
                                    } else {
                                        isSearchOpen = true
                                    }
                                },
                                activeTabLabel = selectedTab.label,
                                isOfflineMode = isOfflineMode,
                                onOfflineClick = {
                                    isSearchOpen = false
                                    activeLibrarySection = LibrarySectionTab.DOWNLOADS
                                    neliViewModel.selectTab(BottomNavTab.LIBRARY)
                                },
                                onBrandClick = {
                                    isSearchOpen = false
                                    searchQuery = ""
                                    neliViewModel.selectTab(BottomNavTab.HOME)
                                },
                                onPremiumClick = {
                                    isSearchOpen = false
                                    searchQuery = ""
                                    showPremiumPage = true
                                },
                                isActiveMember = isPremiumActive,
                                onOpenNeliAi = onOpenNeliAi,
                                isCastActive = isCastActive,
                                onCastClick = { showCastDialog = true },
                                adminSmsMessage = adminSmsMessage
                            )
                        }

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                        ) {
                            mainTabsContent()
                        }
                    }

                    // Tablet Portrait: centered floating pill grouped neatly together; Phone: sleek docked bar
                    AnimatedVisibility(
                        visible = isBottomBarVisible,
                        enter = slideInVertically(animationSpec = tween(90)) { it } + fadeIn(animationSpec = tween(75)),
                        exit = slideOutVertically(animationSpec = tween(80)) { it } + fadeOut(animationSpec = tween(65)),
                        modifier = Modifier.align(Alignment.BottomCenter)
                    ) {
                        if (useTabletFloatingBottomNav) {
                            NeliTabletFloatingBottomNav(
                                selectedTab = selectedTab,
                                onTabSelected = handleBottomTabSelected,
                                activeDownloadCount = downloadingIds.size
                            )
                        } else {
                            NeliBottomBar(
                                selectedTab = selectedTab,
                                onTabSelected = handleBottomTabSelected,
                                activeDownloadCount = downloadingIds.size
                            )
                        }
                    }
                }
            }

            // Dedicated Full-Screen Standalone Live Match Player & Pitch Line-Up Center
            val openMatch = activeStandaloneMatch
            if (openMatch != null) {
                NeliStandaloneMatchPlayerScreen(
                    match = openMatch,
                    allChannels = liveChannels,
                    allMatches = allScheduledMatches,
                    onSelectAnotherMatch = { nextMatch -> activeStandaloneMatch = nextMatch },
                    onSelectLiveChannel = { ch ->
                        activeStandaloneMatch = null
                        activeSportsTeam = null
                        activeSportsPlayer = null
                        handleChannelSelection(ch)
                    },
                    onOpenTeamProfile = { teamReq ->
                        activeSportsPlayer = null
                        activeSportsTeam = teamReq
                    },
                    onOpenPlayerProfile = { playerReq ->
                        activeSportsPlayer = playerReq
                    },
                    onBack = { activeStandaloneMatch = null }
                )
            }

            // Full-Screen Club Profile Overlay (Squad, Fixtures, League Standings & Wikipedia Bio)
            val openTeam = activeSportsTeam
            if (openTeam != null) {
                NeliTeamProfileScreen(
                    request = openTeam,
                    onOpenPlayer = { playerReq ->
                        activeSportsPlayer = playerReq
                    },
                    onOpenMatch = { scheduleItem ->
                        activeSportsTeam = null
                        activeSportsPlayer = null
                        activeStandaloneMatch = scheduleItem
                    },
                    onOpenAnotherTeam = { nextTeam ->
                        activeSportsTeam = nextTeam
                    },
                    onBack = { activeSportsTeam = null }
                )
            }

            // Full-Screen Individual Player Profile Overlay (ESPN Stats + Free Wikipedia REST Bio)
            val openPlayer = activeSportsPlayer
            if (openPlayer != null) {
                NeliPlayerProfileScreen(
                    request = openPlayer,
                    onOpenClub = { clubReq ->
                        activeSportsPlayer = null
                        activeSportsTeam = clubReq
                    },
                    onBack = { activeSportsPlayer = null }
                )
            }

            // Sleek floating Pull-to-Refresh & Online/Offline status pill
            AnimatedVisibility(
                visible = !refreshFeedbackMessage.isNullOrBlank(),
                enter = slideInVertically(animationSpec = tween(95)) { -it } + fadeIn(animationSpec = tween(75)),
                exit = slideOutVertically(animationSpec = tween(85)) { -it } + fadeOut(animationSpec = tween(65)),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 48.dp, start = 20.dp, end = 20.dp)
            ) {
                val msg = refreshFeedbackMessage.orEmpty()
                val isOfflineMsg = msg.contains("offline", ignoreCase = true)
                val accentColor = if (isOfflineMsg) Color(0xFFFFB74D) else NeliGenreCyan
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(NeliSurface.copy(alpha = 0.96f))
                        .border(1.dp, accentColor.copy(alpha = 0.7f), RoundedCornerShape(50))
                        .clickable { neliViewModel.clearRefreshFeedback() }
                        .padding(horizontal = 16.dp, vertical = 9.dp)
                        .testTag("refresh_feedback_pill"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = if (isOfflineMsg) Icons.Default.CloudOff else if (msg.contains("online", true)) Icons.Default.Wifi else Icons.Default.CheckCircle,
                        contentDescription = null,
                        tint = accentColor,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = msg,
                        color = NeliTextPrimary,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // Launch welcome / v2.5 update dialog with notification prompt
            NeliV25WelcomeUpdateDialog()

            // Sleek Download Complete Popup (appears immediately when a download finishes)
            completedDownloadPopup?.let { doneEvent ->
                Box(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 44.dp, start = 16.dp, end = 16.dp)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(NeliSurface)
                        .border(1.5.dp, NeliGenreCyan.copy(alpha = 0.75f), RoundedCornerShape(18.dp))
                        .padding(14.dp)
                        .testTag("download_completed_popup")
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(NeliLogoButtonBrush),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.PlayArrow,
                                contentDescription = "Download Complete",
                                tint = Color.White,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Download Complete!",
                                color = NeliGenreCyan,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                            Text(
                                text = doneEvent.title,
                                color = NeliTextPrimary,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (doneEvent.sizeLabel.isNotBlank()) {
                                Text(
                                    text = "${doneEvent.sizeLabel} • Ready offline",
                                    color = NeliTextSecondary,
                                    fontSize = 11.sp
                                )
                            }
                        }
                        Text(
                            text = "Watch",
                            color = Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.ExtraBold,
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(NeliLogoButtonBrush)
                                .clickable {
                                    OfflineDownloadManager.dismissCompletedPopup()
                                    activeLibrarySection = LibrarySectionTab.DOWNLOADS
                                    neliViewModel.selectTab(BottomNavTab.LIBRARY)
                                }
                                .padding(horizontal = 12.dp, vertical = 7.dp)
                                .testTag("download_completed_watch_btn")
                        )
                    }
                }
            }
        }

        // Full-screen overlay layers (Genre, Media Details, Premium) rendered ABOVE the live tabs
        // so returning to Homepage from any detail/genre/premium page is instant (0ms, zero reload)!
        if (genreToShow != null && selectedMedia == null && !showPremiumPage) {
            NeliplayGenreScreen(
                genreTitle = genreToShow,
                mediaCatalog = mediaCatalog,
                isTvDevice = isTvDevice,
                onBack = { neliViewModel.closeGenrePage() },
                onMediaSelected = { media ->
                    openMediaSafely(media)
                },
                modifier = Modifier.fillMaxSize()
            )
        }

        if (selectedMedia != null && !showPremiumPage) {
            val seriesEpisodes = remember(selectedMedia.id, episodesCatalog) {
                if (selectedMedia.isSeries) {
                    MediaContentRepository.getEpisodesForSeries(selectedMedia.id)
                } else {
                    emptyList()
                }
            }
            val recommended = remember(selectedMedia.id, selectedMedia.genre, mediaCatalog) {
                MediaContentRepository.getRelatedMedia(selectedMedia.id, selectedMedia.genre)
            }
            Box(modifier = Modifier.fillMaxSize()) {
                MediaDetailScreen(
                    media = selectedMedia,
                    episodes = seriesEpisodes,
                    recommendedMedia = recommended,
                    isInWatchlist = watchlistIds.contains(selectedMedia.id),
                    isDownloaded = downloadedIds.contains(selectedMedia.id),
                    downloadedIds = downloadedIds,
                    downloads = downloads,
                    downloadProgress = downloadProgress,
                    downloadBannerMessage = downloadBannerMessage,
                    sharedInlinePlayerController = sharedInlinePlayerController,
                    onAcquireInlinePlayer = onAcquireInlinePlayer,
                    onExpandInlineToFullscreen = { playable ->
                        val resolvedChannel = OfflineDownloadManager.resolveOfflineAwareChannel(
                            context = context,
                            channel = playable,
                            downloads = downloads
                        )
                        if (onExpandInlineToFullscreen != null) {
                            onExpandInlineToFullscreen(resolvedChannel)
                        } else {
                            handleChannelSelection(resolvedChannel)
                        }
                    },
                    onBack = {
                        val wasOfflineOrDownloaded = downloadedIds.contains(selectedMedia.id) ||
                            selectedMedia.isAdult ||
                            !com.example.ads.NeliAdManager.isDeviceOnline(context)
                        // Pop Details screen FIRST on frame 0 so Back feels instantaneous, then clean up & check ad after frame
                        neliViewModel.navigateBackFromMediaDetails()
                        onReleaseInlinePlayer?.invoke()
                        if (!wasOfflineOrDownloaded) {
                            val hostAct = com.example.data.AuthenticationRepository.findActivity(context)
                            if (hostAct != null) {
                                hostAct.window?.decorView?.post {
                                    if (!hostAct.isFinishing && !hostAct.isDestroyed) {
                                        com.example.ads.NeliAdManager.showExitToCatalogInterstitial(hostAct, "media_details_exit")
                                    }
                                }
                            }
                        }
                    },
                    onPlayChannel = { playable ->
                        val resolvedChannel = OfflineDownloadManager.resolveOfflineAwareChannel(
                            context = context,
                            channel = playable,
                            downloads = downloads
                        )
                        handleChannelSelection(resolvedChannel)
                    },
                    onToggleWatchlist = { neliViewModel.toggleWatchlist(it) },
                    onDownloadMedia = { target ->
                        com.example.ads.NeliAdManager.requestDownloadWithQuotaGate(
                            context = context,
                            contentTitle = target.title,
                            isSeries = target.isSeries
                        ) {
                            neliViewModel.addDownload(target)
                        }
                    },
                    onDownloadEpisode = { ep ->
                        com.example.ads.NeliAdManager.requestDownloadWithQuotaGate(
                            context = context,
                            contentTitle = "${selectedMedia.title} • Ep ${ep.episodeNumber}",
                            isSeries = true
                        ) {
                            neliViewModel.addEpisodeDownload(
                                episode = ep,
                                seriesTitle = selectedMedia.title,
                                seriesPoster = selectedMedia.posterUrl
                            )
                        }
                    },
                    onDownloadMediaWithQuality = { media, quality ->
                        com.example.ads.NeliAdManager.requestDownloadWithQuotaGate(
                            context = context,
                            contentTitle = media.title,
                            isSeries = media.isSeries
                        ) {
                            neliViewModel.addDownload(media, quality)
                        }
                    },
                    onDownloadEpisodeWithQuality = { ep, quality ->
                        com.example.ads.NeliAdManager.requestDownloadWithQuotaGate(
                            context = context,
                            contentTitle = "${selectedMedia.title} • Ep ${ep.episodeNumber}",
                            isSeries = true
                        ) {
                            neliViewModel.addEpisodeDownload(
                                episode = ep,
                                seriesTitle = selectedMedia.title,
                                seriesPoster = selectedMedia.posterUrl,
                                quality = quality
                            )
                        }
                    },
                    onSelectRecommendedMedia = { rec ->
                        openMediaSafely(rec)
                    },
                    onOpenGenre = { genre ->
                        onReleaseInlinePlayer?.invoke()
                        neliViewModel.navigateBackFromMediaDetails()
                        neliViewModel.openGenrePage(genre)
                    },
                    onOpenDownloadsTab = {
                        onReleaseInlinePlayer?.invoke()
                        neliViewModel.navigateBackFromMediaDetails()
                        neliViewModel.closeGenrePage()
                        activeLibrarySection = LibrarySectionTab.DOWNLOADS
                        neliViewModel.selectTab(BottomNavTab.LIBRARY)
                    },
                    onDismissDownloadBanner = {
                        neliViewModel.dismissDownloadBanner()
                    },
                    modifier = Modifier.fillMaxSize()
                )
            }
        }

        if (showPremiumPage && !isTvDevice) {
            NeliNewPremiumScreen(
                currentUser = currentUser,
                onBackToHome = {
                    showPremiumPage = false
                    isSearchOpen = false
                    neliViewModel.selectTab(BottomNavTab.HOME)
                },
                modifier = Modifier.fillMaxSize()
            )
        }
        }
    }
}

/**
 * HOME TAB: Pure-Black Netflix-Style Streaming Cinema Homepage.
 *
 * Engineered for silky 60/120fps scrolling:
 * - Single flat LazyColumn with stable keys and contentType on every item
 * - Lock/subscription state lifted once instead of subscribing inside each card
 * - Full-bleed edge-to-edge cinematic Hero Carousel with floating NeliTv brand mark
 * - Clean 2-column All Channels cinema tiles + Movies & Series 2:3 poster rail
 */
@Composable
private fun <T> rememberFrozenWhileHidden(visible: Boolean, value: T): T {
    val holder = remember { arrayOf<Any?>(value) }
    if (visible) {
        holder[0] = value
    }
    @Suppress("UNCHECKED_CAST")
    return holder[0] as T
}

@Composable
private fun PersistentTabSlot(
    visible: Boolean,
    content: @Composable () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .layout { measurable, constraints ->
                // Skip measuring hidden tabs completely (0ms hidden cost) while preserving Composition & LazyListState
                if (!visible) {
                    layout(0, 0) {}
                } else {
                    val placeable = measurable.measure(constraints)
                    layout(placeable.width, placeable.height) {
                        placeable.place(0, 0)
                    }
                }
            }
    ) {
        content()
    }
}

private object LiveTvCountryUiCache {
    private val cache = java.util.concurrent.ConcurrentHashMap<String, List<LiveChannel>>()
    fun get(countryCode: String): List<LiveChannel>? = cache[countryCode.uppercase(java.util.Locale.US)]
    fun put(countryCode: String, channels: List<LiveChannel>) {
        if (channels.isNotEmpty()) {
            cache[countryCode.uppercase(java.util.Locale.US)] = channels
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LiveTvHomeTab(
    liveChannels: List<LiveChannel>,
    mediaCatalog: List<MediaContent>,
    selectedCategory: String,
    listState: androidx.compose.foundation.lazy.LazyListState,
    isOfflineMode: Boolean,
    isRefreshing: Boolean,
    isTvDevice: Boolean,
    isScreenActive: Boolean = true,
    isPremiumActive: Boolean,
    lockedChannelIds: Set<String>,
    lockAllForFree: Boolean,
    isCastActive: Boolean,
    onCastClick: () -> Unit,
    onSearchClick: () -> Unit,
    onOpenDiscovery: () -> Unit,
    onMediaSelected: (MediaContent) -> Unit,
    onRefresh: () -> Unit,
    onOpenDownloads: () -> Unit,
    onCategorySelected: (String) -> Unit,
    onChannelSelected: (LiveChannel) -> Unit,
    adminSmsMessage: String = "",
    adminBannerPlacement: AdminBannerPlacement = AdminBannerPlacement.BELOW_SLIDER
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val pullToRefreshState = rememberPullToRefreshState()
    val lockAllAzamForFree by NeliAdminManager.areAllAzamChannelsLocked.collectAsState()
    val regionInfo by com.example.data.UserLocationManager.regionInfo.collectAsState()

    val allPrioritizedChannels = remember(liveChannels, regionInfo.countryCode, regionInfo.isTanzania) {
        ChannelRepository.getPrioritizedAllChannels(liveChannels)
    }

    // 1-based channel numbers for Smart TV remote number surfing (1 = Azam One, 2 = Azam Two, ...)
    val tvChannelNumberById = remember(allPrioritizedChannels, isTvDevice) {
        if (!isTvDevice) emptyMap()
        else allPrioritizedChannels.withIndex().associate { (index, ch) -> ch.id to (index + 1) }
    }

    // Mobile portrait channel posters vs Smart TV widescreen Live TV showcase slides
    val heroSlides = remember(allPrioritizedChannels, isTvDevice) {
        if (isTvDevice) {
            buildSmartTvHeroSlides(allPrioritizedChannels)
        } else {
            buildMobilePortraitHeroSlides(allPrioritizedChannels)
        }
    }

    var selectedCountryCode by rememberSaveable { mutableStateOf("ALL") }
    var showAllCountriesSheet by remember { mutableStateOf(false) }
    var showLiveTvSearchModal by remember { mutableStateOf(false) }
    var activeCountryChannels by remember {
        mutableStateOf<List<LiveChannel>>(LiveTvCountryUiCache.get(selectedCountryCode).orEmpty())
    }
    var isLoadingCountryChannels by remember { mutableStateOf(false) }
    val latestPrioritizedChannels by androidx.compose.runtime.rememberUpdatedState(allPrioritizedChannels)

    val selectedCountryEntry = remember(selectedCountryCode) {
        com.example.model.WorldCountriesDirectory.findByCodeOrName(selectedCountryCode)
            ?: com.example.model.WorldCountriesDirectory.ALL_NATIONS
    }

    // Key ONLY on selectedCountryCode so scrolling or background catalog refreshes NEVER reset or flicker the Live TV list!
    LaunchedEffect(selectedCountryCode) {
        if (selectedCountryCode.equals("ALL", ignoreCase = true)) {
            activeCountryChannels = emptyList()
            isLoadingCountryChannels = false
        } else {
            val baseSnapshot = latestPrioritizedChannels
            val memCached = LiveTvCountryUiCache.get(selectedCountryCode)
            if (!memCached.isNullOrEmpty()) {
                activeCountryChannels = memCached
                isLoadingCountryChannels = false
                return@LaunchedEffect
            }
            val instantCached = com.example.data.WorldIptvCountryDirectoryClient.getCachedCountryChannels(
                countryCode = selectedCountryCode,
                baseChannels = baseSnapshot
            )
            if (instantCached.isNotEmpty()) {
                activeCountryChannels = instantCached
                LiveTvCountryUiCache.put(selectedCountryCode, instantCached)
            }
            isLoadingCountryChannels = instantCached.isEmpty()
            val fetched = com.example.data.WorldIptvCountryDirectoryClient.fetchCountryChannels(
                context = context,
                countryCode = selectedCountryCode,
                baseChannels = baseSnapshot
            )
            if (fetched.isNotEmpty()) {
                activeCountryChannels = fetched
                LiveTvCountryUiCache.put(selectedCountryCode, fetched)
            }
            isLoadingCountryChannels = false
        }
    }

    val universalAllNationsChannels = remember(allPrioritizedChannels) {
        com.example.data.WorldIptvCountryDirectoryClient.getUniversalChannelsForAllNations(allPrioritizedChannels)
    }

    val activeSourceChannels = remember(selectedCountryCode, allPrioritizedChannels, activeCountryChannels) {
        if (selectedCountryCode.equals("ALL", ignoreCase = true)) {
            val mergedAll = LinkedHashMap<String, LiveChannel>()
            allPrioritizedChannels.forEach { ch ->
                mergedAll[ChannelRepository.normalizeChannelMatchKey(ch.name).ifBlank { ch.id }] = ch
            }
            com.example.data.GlobalCountryChannelCatalog.curatedWorldChannels.forEach { entry ->
                val ch = entry.toLiveChannel()
                if (!ChannelRepository.isExcludedChannel(ch.name, ch.id) &&
                    ChannelRepository.isChannelAllowedInCurrentRegion(ch)
                ) {
                    val key = ChannelRepository.normalizeChannelMatchKey(ch.name).ifBlank { ch.id }
                    if (!mergedAll.containsKey(key)) {
                        mergedAll[key] = ch
                    }
                }
            }
            mergedAll.values.toList()
        } else {
            activeCountryChannels
        }
    }

    val liveCategories = remember {
        listOf("All Channels", "News", "Sports", "Movies", "Kids", "Music", "Other")
    }

    val isAllSelected = selectedCategory.equals("All", true) || selectedCategory.equals("All Channels", true)
    val isCountryScoped = !selectedCountryCode.equals("ALL", ignoreCase = true)

    val filteredChannels = remember(selectedCategory, activeSourceChannels, universalAllNationsChannels, isCountryScoped) {
        fun matchesCategory(ch: LiveChannel, catName: String): Boolean {
            val resolvedCat = com.example.model.WorldChannelCategory.fromRawTag(
                raw = ch.categories.joinToString(" "),
                title = ch.name
            )
            return when {
                catName.equals("News", true) -> {
                    resolvedCat == com.example.model.WorldChannelCategory.NEWS ||
                        ch.name.equals("utv", ignoreCase = true) ||
                        ch.name.startsWith("utv ", ignoreCase = true)
                }
                catName.equals("Sports", true) -> {
                    resolvedCat == com.example.model.WorldChannelCategory.SPORTS
                }
                catName.equals("Movies", true) -> {
                    resolvedCat == com.example.model.WorldChannelCategory.MOVIES
                }
                catName.equals("Kids", true) -> {
                    resolvedCat == com.example.model.WorldChannelCategory.KIDS ||
                        ch.name.contains("mr bean", ignoreCase = true) ||
                        ch.name.contains("mr. bean", ignoreCase = true)
                }
                catName.equals("Music", true) -> {
                    resolvedCat == com.example.model.WorldChannelCategory.MUSIC
                }
                catName.equals("Other", true) -> {
                    resolvedCat == com.example.model.WorldChannelCategory.ENTERTAINMENT ||
                        resolvedCat == com.example.model.WorldChannelCategory.DOCUMENTARY ||
                        resolvedCat == com.example.model.WorldChannelCategory.GENERAL
                }
                else -> ch.categories.any { it.equals(catName, true) }
            }
        }

        if (isAllSelected) {
            activeSourceChannels
        } else {
            val primaryMatched = activeSourceChannels.filter { matchesCategory(it, selectedCategory) }
            // Keep Universal Kids/Animations, Mr. Bean & World Sports available inside EVERY nation
            if (isCountryScoped && (selectedCategory.equals("Kids", true) || selectedCategory.equals("Sports", true))) {
                val merged = LinkedHashMap<String, LiveChannel>()
                primaryMatched.forEach { ch ->
                    merged[ChannelRepository.normalizeChannelMatchKey(ch.name).ifBlank { ch.id }] = ch
                }
                universalAllNationsChannels
                    .filter { matchesCategory(it, selectedCategory) }
                    .forEach { ch ->
                        val k = ChannelRepository.normalizeChannelMatchKey(ch.name).ifBlank { ch.id }
                        if (!merged.containsKey(k)) merged[k] = ch
                    }
                merged.values.toList()
            } else {
                primaryMatched
            }
        }
    }

    // Extra universal Kids, Mr. Bean & World Sports section shown below a country's channels when viewing "All"
    val extraUniversalForCountry = remember(isCountryScoped, isAllSelected, filteredChannels, universalAllNationsChannels) {
        if (!isCountryScoped || !isAllSelected) {
            emptyList()
        } else {
            val existingKeys = filteredChannels.mapTo(HashSet()) {
                ChannelRepository.normalizeChannelMatchKey(it.name).ifBlank { it.id }
            }
            universalAllNationsChannels.filter { ch ->
                val k = ChannelRepository.normalizeChannelMatchKey(ch.name).ifBlank { ch.id }
                k !in existingKeys
            }
        }
    }

    // Lift lock evaluation ONCE for the entire channel list (zero StateFlow churn per tile during fast scroll)
    val lockedChannelIdLookup = remember(
        filteredChannels,
        extraUniversalForCountry,
        lockAllForFree,
        lockAllAzamForFree,
        lockedChannelIds,
        isPremiumActive,
        isTvDevice,
        regionInfo.isTanzania
    ) {
        if (isTvDevice || !regionInfo.isTanzania) {
            emptySet()
        } else {
            (filteredChannels + extraUniversalForCountry).mapNotNull { ch ->
                val locked = NeliAdminManager.isChannelLockedForUser(
                    channelId = ch.id,
                    channelObj = ch,
                    isPremiumActive = isPremiumActive,
                    context = context
                )
                if (locked) ch.id else null
            }.toHashSet()
        }
    }

    val screenProfile = rememberNeliScreenProfile()
    // On Android TV, the 232dp side navigation rail narrows the content canvas;
    // 3 spacious 16:10 columns on 1080p TVs (4 on >=1220dp ultra-wide) prevents cramped cards.
    val columnsPerRow = if (isTvDevice) {
        if (screenProfile.widthDp >= 1220) 4 else 3
    } else {
        screenProfile.liveChannelGridColumns
    }

    // Live TV tab displays channels in clean widescreen rows
    val allChannelRows = remember(filteredChannels, columnsPerRow) {
        filteredChannels.chunked(columnsPerRow)
    }
    val extraUniversalRows = remember(extraUniversalForCountry, columnsPerRow) {
        extraUniversalForCountry.chunked(columnsPerRow)
    }

    // Group channels cleanly by Country when browsing "All Nations" + "All Channels"
    val countryGroupedSections = remember(isCountryScoped, isAllSelected, filteredChannels) {
        if (isCountryScoped || !isAllSelected) {
            emptyList()
        } else {
            val azamTopList = mutableListOf<LiveChannel>()
            val tzList = mutableListOf<LiveChannel>()
            val ukList = mutableListOf<LiveChannel>()
            val usList = mutableListOf<LiveChannel>()
            val europeList = mutableListOf<LiveChannel>()
            val kidsUniversalList = mutableListOf<LiveChannel>()
            val worldSportsList = mutableListOf<LiveChannel>()
            val africaAsiaIntlList = mutableListOf<LiveChannel>()

            filteredChannels.forEach { ch ->
                val cat = com.example.model.WorldChannelCategory.fromRawTag(
                    ch.categories.joinToString(" "),
                    ch.name
                )
                val cCode = ch.countryCode.uppercase()
                val cName = ch.country.trim().lowercase()
                val nLower = ch.name.trim().lowercase()
                when {
                    ChannelRepository.isAzamBouquetChannel(ch) ||
                        nLower == "utv" || nLower.startsWith("utv ") ||
                        nLower == "kix" || nLower.startsWith("kix ") ||
                        nLower.contains("clown tv") || nLower.contains("crown tv") -> azamTopList.add(ch)
                    ch.isTanzaniaChannel || cCode == "TZ" || cName == "tanzania" -> tzList.add(ch)
                    cat == com.example.model.WorldChannelCategory.KIDS ||
                        ch.name.contains("mr bean", ignoreCase = true) ||
                        ch.name.contains("mr. bean", ignoreCase = true) -> kidsUniversalList.add(ch)
                    cCode == "GB" || cName == "uk" || cName == "united kingdom" -> ukList.add(ch)
                    cCode == "US" || cName == "usa" || cName == "united states" -> usList.add(ch)
                    cCode in setOf("FR", "DE", "ES", "IT", "AT", "CH", "NL", "PT", "DK") ||
                        cName in setOf("france", "germany", "spain", "italy", "europe", "austria", "switzerland", "denmark") -> europeList.add(ch)
                    cat == com.example.model.WorldChannelCategory.SPORTS -> worldSportsList.add(ch)
                    else -> africaAsiaIntlList.add(ch)
                }
            }

            buildList<Triple<String, String, List<LiveChannel>>> {
                if (azamTopList.isNotEmpty()) add(Triple("📺 Azam TV Live", "TZ", azamTopList))
                if (tzList.isNotEmpty()) add(Triple("🇹🇿 Tanzania Live TV", "TZ", tzList))
                if (kidsUniversalList.isNotEmpty()) add(Triple("🧸 Kids, Animations & Mr. Bean (All Nations)", "KIDS_ALL", kidsUniversalList))
                if (ukList.isNotEmpty()) add(Triple("🇬🇧 United Kingdom", "GB", ukList))
                if (usList.isNotEmpty()) add(Triple("🇺🇸 United States", "US", usList))
                if (europeList.isNotEmpty()) add(Triple("🇪🇺 Europe Live TV", "FR", europeList))
                if (worldSportsList.isNotEmpty()) add(Triple("⚽ World Sports (All Nations)", "SPORTS_ALL", worldSportsList))
                if (africaAsiaIntlList.isNotEmpty()) add(Triple("🌍 Africa, Asia & Global TV", "ALL", africaAsiaIntlList))
            }
        }
    }

    val cutoutTop = WindowInsets.displayCutout.asPaddingValues().calculateTopPadding()
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    // Push app header banner slightly lower on mobile so it sits cleanly below Android's status bar
    val safeTopInset = if (isTvDevice) 8.dp else maxOf(cutoutTop, statusTop, 24.dp) + 14.dp

    PullToRefreshBox(
        isRefreshing = isRefreshing,
        onRefresh = onRefresh,
        state = pullToRefreshState,
        indicator = {
            PullToRefreshDefaults.Indicator(
                state = pullToRefreshState,
                isRefreshing = isRefreshing,
                containerColor = Color(0xFF0B1122),
                color = NeliMagenta,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = safeTopInset)
            )
        },
        modifier = Modifier
            .fillMaxSize()
            .background(NeliBackground)
            .testTag("live_tv_pull_to_refresh_box")
    ) {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .testTag("channels_grid"),
            contentPadding = PaddingValues(bottom = if (isTvDevice) 32.dp else 24.dp)
        ) {
            // 1. Live TV Hero Banner Carousel: Smart TV dedicated 16:9 Live TV Showcase; Mobile portrait poster carousel
            if (heroSlides.isNotEmpty()) {
                if (adminSmsMessage.isNotBlank() && adminBannerPlacement == AdminBannerPlacement.ABOVE_SLIDER) {
                    item(key = "admin_sms_above_slider", contentType = "admin_banner") {
                        AdminTopSmsNotificationBanner(
                            smsMessage = adminSmsMessage,
                            modifier = Modifier
                                .padding(top = safeTopInset, start = if (isTvDevice) 24.dp else 16.dp, end = if (isTvDevice) 24.dp else 16.dp, bottom = 6.dp)
                                .clip(RoundedCornerShape(10.dp))
                        )
                    }
                }

                item(key = "netflix_hero_carousel", contentType = "hero") {
                    if (isTvDevice) {
                        SmartTvLiveHeroSlider(
                            heroSlides = heroSlides,
                            channelNumberById = tvChannelNumberById,
                            onPlayChannel = onChannelSelected
                        )
                    } else {
                        LiveTvHeroBanner(
                            heroSlides = heroSlides,
                            topInset = if (adminSmsMessage.isNotBlank() && adminBannerPlacement == AdminBannerPlacement.ABOVE_SLIDER) 10.dp else safeTopInset,
                            showFloatingTopChrome = true,
                            isTvDevice = false,
                            isScreenActive = isScreenActive,
                            selectedCountry = selectedCountryEntry,
                            isLoadingCountry = isLoadingCountryChannels,
                            onOpenLiveTvSearch = { showLiveTvSearchModal = true },
                            onOpenCountryDirectory = { showAllCountriesSheet = true },
                            onPlayChannel = onChannelSelected
                        )
                    }
                }

                if (adminSmsMessage.isNotBlank() && adminBannerPlacement == AdminBannerPlacement.BELOW_SLIDER) {
                    item(key = "admin_sms_below_slider", contentType = "admin_banner") {
                        AdminTopSmsNotificationBanner(
                            smsMessage = adminSmsMessage,
                            modifier = Modifier
                                .padding(horizontal = 16.dp, vertical = 6.dp)
                                .clip(RoundedCornerShape(10.dp))
                        )
                    }
                }
            } else {
                item(key = "home_top_spacer", contentType = "spacer") {
                    Spacer(modifier = Modifier.height(safeTopInset))
                }
            }

            // Offline status banner (compact & high contrast)
            if (isOfflineMode) {
                item(key = "homepage_offline_banner_item", contentType = "offline_banner") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 8.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(0xFF1A140C))
                            .border(1.dp, Color(0x55F59E0B), RoundedCornerShape(10.dp))
                            .padding(horizontal = 12.dp, vertical = 10.dp)
                            .testTag("homepage_offline_banner"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.CloudOff,
                            contentDescription = "Offline",
                            tint = Color(0xFFFBBF24),
                            modifier = Modifier
                                .size(18.dp)
                                .testTag("homepage_offline_icon")
                        )
                        Text(
                            text = "You're offline • Live TV streams require an internet connection.",
                            color = Color(0xFFFDE68A),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            // 2A. World Countries Selector Bar (All Nations + Featured Countries + 195+ Countries Directory)
            item(key = "live_tv_world_country_bar_item", contentType = "world_country_bar") {
                com.example.ui.components.WorldCountryQuickBar(
                    selectedCountryCode = selectedCountryCode,
                    isLoadingCountry = isLoadingCountryChannels,
                    isTanzaniaUser = regionInfo.isTanzania,
                    isTvDevice = isTvDevice,
                    onSelectCountry = { country ->
                        selectedCountryCode = country.code
                    },
                    onOpenAllCountriesPicker = {
                        showAllCountriesSheet = true
                    }
                )
            }

            // 2B. Sleek Category Filter Pills right below Country Selector (All, News, Sports, Movies, Kids, Music, Other)
            item(key = "live_tv_category_chips_item", contentType = "category_chips") {
                LazyRow(
                    contentPadding = PaddingValues(
                        horizontal = if (isTvDevice) 24.dp else 18.dp,
                        vertical = if (isTvDevice) 8.dp else 8.dp
                    ),
                    horizontalArrangement = Arrangement.spacedBy(if (isTvDevice) 12.dp else 10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("live_tv_category_chips")
                ) {
                    items(
                        items = liveCategories,
                        key = { "cat_chip_$it" },
                        contentType = { "category_chip" }
                    ) { category ->
                        val isSelected = category.equals(selectedCategory, ignoreCase = true) ||
                            (category == "All Channels" && isAllSelected)
                        val selectLiveCatAction: () -> Unit = {
                            onCategorySelected(if (category == "All Channels") "All" else category)
                            coroutineScope.launch {
                                listState.scrollToItem(0)
                            }
                        }
                        Box(
                            modifier = Modifier
                                .tvGeminiFocusable(
                                    shape = RoundedCornerShape(20.dp),
                                    focusScale = if (isTvDevice) 1.04f else 1.06f,
                                    borderWidth = 2.dp,
                                    onClick = selectLiveCatAction
                                )
                                .clip(RoundedCornerShape(20.dp))
                                .then(
                                    if (isSelected) {
                                        Modifier.background(NeliLogoButtonBrush)
                                    } else {
                                        Modifier.background(if (isTvDevice) Color(0xFF101522) else Color(0xFF141414))
                                    }
                                )
                                .border(
                                    width = 1.dp,
                                    color = if (isSelected) com.example.ui.theme.NeliWarmOrange.copy(alpha = 0.85f) else Color.White.copy(alpha = if (isTvDevice) 0.16f else 0.12f),
                                    shape = RoundedCornerShape(20.dp)
                                )
                                .clickable(onClick = selectLiveCatAction)
                                .padding(
                                    horizontal = if (isTvDevice) 18.dp else 16.dp,
                                    vertical = if (isTvDevice) 9.dp else 8.dp
                                )
                                .testTag("live_cat_chip_$category")
                        ) {
                            Text(
                                text = category,
                                color = if (isSelected) Color.White else Color(0xFFD4D4D8),
                                fontSize = if (isTvDevice) 13.sp else 12.5.sp,
                                fontWeight = if (isSelected) FontWeight.ExtraBold else FontWeight.SemiBold,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
            }

            // 3. Active Country / Category Section Header
            item(key = "all_channels_section_header", contentType = "section_header") {
                val sectionTitle = when {
                    isCountryScoped && isAllSelected -> "${selectedCountryEntry.flag} ${selectedCountryEntry.name} Live TV"
                    isCountryScoped -> "${selectedCountryEntry.flag} ${selectedCountryEntry.name} • $selectedCategory"
                    isAllSelected -> "All Live Channels"
                    else -> "$selectedCategory Channels"
                }
                val actionLabel = when {
                    isLoadingCountryChannels -> "Syncing..."
                    isCountryScoped || !isAllSelected -> "Show All"
                    else -> "${filteredChannels.size} Live"
                }
                NetflixSectionHeader(
                    title = sectionTitle,
                    actionText = actionLabel,
                    showArrow = isCountryScoped || !isAllSelected,
                    onActionClick = {
                        if (isCountryScoped || !isAllSelected) {
                            selectedCountryCode = "ALL"
                            onCategorySelected("All")
                            coroutineScope.launch {
                                listState.scrollToItem(0)
                            }
                        }
                    },
                    onRefreshClick = {
                        if (isCountryScoped) {
                            coroutineScope.launch {
                                isLoadingCountryChannels = true
                                activeCountryChannels = com.example.data.WorldIptvCountryDirectoryClient.fetchCountryChannels(
                                    context = context,
                                    countryCode = selectedCountryCode,
                                    baseChannels = allPrioritizedChannels,
                                    forceRefresh = true
                                )
                                isLoadingCountryChannels = false
                            }
                        } else {
                            onRefresh()
                        }
                    },
                    isRefreshing = isRefreshing || isLoadingCountryChannels,
                    isTvDevice = isTvDevice
                )
            }

            // 4. Empty state, Country-Grouped Sections (All Nations), or Country/Category Grid Rows
            if (allChannelRows.isEmpty()) {
                item(key = "empty_live_channels_retry_card", contentType = "empty_state") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 20.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color(0xFF121212))
                            .border(1.dp, Color(0xFF262626), RoundedCornerShape(14.dp))
                            .padding(22.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = null,
                            tint = NeliMagenta,
                            modifier = Modifier.size(32.dp)
                        )
                        Text(
                            text = if (isRefreshing || isLoadingCountryChannels) {
                                "Loading Live TV channels..."
                            } else {
                                "No Live TV channels available right now. Check your internet connection and tap Retry."
                            },
                            color = Color.White,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            textAlign = TextAlign.Center
                        )
                        Button(
                            onClick = onRefresh,
                            colors = ButtonDefaults.buttonColors(containerColor = NeliMagenta),
                            shape = RoundedCornerShape(24.dp),
                            modifier = Modifier.testTag("empty_channels_retry_button")
                        ) {
                            Text(
                                text = "Retry",
                                color = Color.White,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            } else if (countryGroupedSections.isNotEmpty()) {
                countryGroupedSections.forEachIndexed { secIdx, (secTitle, secTargetCode, secChannels) ->
                    val canJumpToCountry = secTargetCode.length == 2
                    val canJumpToCategory = secTargetCode == "KIDS_ALL" || secTargetCode == "SPORTS_ALL"
                    item(key = "country_group_header_${secIdx}_$secTargetCode", contentType = "section_header") {
                        NetflixSectionHeader(
                            title = secTitle,
                            actionText = when {
                                canJumpToCountry -> "See All (${secChannels.size})"
                                canJumpToCategory -> "See All"
                                else -> "${secChannels.size} Live"
                            },
                            showArrow = canJumpToCountry || canJumpToCategory,
                            onActionClick = {
                                when {
                                    canJumpToCountry -> {
                                        selectedCountryCode = secTargetCode
                                        coroutineScope.launch { listState.scrollToItem(0) }
                                    }
                                    secTargetCode == "KIDS_ALL" -> {
                                        onCategorySelected("Kids")
                                        coroutineScope.launch { listState.scrollToItem(0) }
                                    }
                                    secTargetCode == "SPORTS_ALL" -> {
                                        onCategorySelected("Sports")
                                        coroutineScope.launch { listState.scrollToItem(0) }
                                    }
                                }
                            },
                            onRefreshClick = null,
                            isRefreshing = false,
                            isTvDevice = isTvDevice
                        )
                    }
                    val sectionRows = secChannels.chunked(columnsPerRow)
                    itemsIndexed(
                        items = sectionRows,
                        key = { rIdx, row -> "cg_row_${secIdx}_${secTargetCode}_${rIdx}_${row.joinToString("_") { it.id }}" },
                        contentType = { _, _ -> "channel_row" }
                    ) { rowIndex, rowItems ->
                        ChannelGridRowItem(
                            rowItems = rowItems,
                            columnsPerRow = columnsPerRow,
                            lockedChannelIds = lockedChannelIdLookup,
                            channelNumberById = tvChannelNumberById,
                            isTvMode = isTvDevice,
                            rowStartIndex = rowIndex * columnsPerRow,
                            onChannelSelected = onChannelSelected,
                            modifier = Modifier.testTag("country_group_${secIdx}_row_$rowIndex")
                        )
                    }
                }
            } else {
                itemsIndexed(
                    items = allChannelRows,
                    key = { rowIdx, row -> "ch_row_${selectedCountryCode}_${selectedCategory}_${rowIdx}_${row.joinToString("_") { it.id }}" },
                    contentType = { _, _ -> "channel_row" }
                ) { rowIndex, rowItems ->
                    ChannelGridRowItem(
                        rowItems = rowItems,
                        columnsPerRow = columnsPerRow,
                        lockedChannelIds = lockedChannelIdLookup,
                        channelNumberById = tvChannelNumberById,
                        isTvMode = isTvDevice,
                        rowStartIndex = rowIndex * columnsPerRow,
                        onChannelSelected = onChannelSelected,
                        modifier = Modifier.testTag("all_channels_vertical_block_$rowIndex")
                    )
                }
            }

            // 5. Universal Kids, Animations, Mr. Bean & World Sports (Always available in EVERY country)
            if (extraUniversalRows.isNotEmpty()) {
                item(key = "universal_all_nations_section_header", contentType = "section_header") {
                    NetflixSectionHeader(
                        title = "🌍 Kids, Mr. Bean & World Sports",
                        actionText = "${extraUniversalForCountry.size} All Nations",
                        showArrow = false,
                        onActionClick = {},
                        onRefreshClick = null,
                        isRefreshing = false,
                        isTvDevice = isTvDevice
                    )
                }
                itemsIndexed(
                    items = extraUniversalRows,
                    key = { rowIdx, row -> "univ_row_${selectedCountryCode}_${rowIdx}_${row.joinToString("_") { it.id }}" },
                    contentType = { _, _ -> "channel_row" }
                ) { rowIndex, rowItems ->
                    ChannelGridRowItem(
                        rowItems = rowItems,
                        columnsPerRow = columnsPerRow,
                        lockedChannelIds = lockedChannelIdLookup,
                        channelNumberById = tvChannelNumberById,
                        isTvMode = isTvDevice,
                        rowStartIndex = rowIndex * columnsPerRow,
                        onChannelSelected = onChannelSelected,
                        modifier = Modifier.testTag("universal_channels_vertical_block_$rowIndex")
                    )
                }
            }
            // ZERO Ads on Live TV page (clean, flicker-free scrolling across all countries & categories)
        }
    }

    if (showAllCountriesSheet) {
        com.example.ui.components.WorldCountriesPickerSheet(
            selectedCountryCode = selectedCountryCode,
            onSelectCountry = { country ->
                selectedCountryCode = country.code
                coroutineScope.launch {
                    listState.scrollToItem(0)
                }
            },
            onDismiss = { showAllCountriesSheet = false }
        )
    }

    if (showLiveTvSearchModal) {
        com.example.ui.components.LiveTvDedicatedSearchModal(
            baseChannels = allPrioritizedChannels,
            activeCountryChannels = activeCountryChannels,
            onSelectChannel = { ch -> onChannelSelected(ch) },
            onSelectCountry = { country ->
                selectedCountryCode = country.code
                coroutineScope.launch {
                    listState.scrollToItem(0)
                }
            },
            onDismiss = { showLiveTvSearchModal = false }
        )
    }
}

@Composable
private fun ChannelGridRowItem(
    rowItems: List<LiveChannel>,
    columnsPerRow: Int,
    lockedChannelIds: Set<String>,
    channelNumberById: Map<String, Int> = emptyMap(),
    isTvMode: Boolean = false,
    rowStartIndex: Int = 0,
    onChannelSelected: (LiveChannel) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(
                horizontal = if (isTvMode) 24.dp else 18.dp,
                vertical = if (isTvMode) 9.dp else 12.dp
            ),
        horizontalArrangement = Arrangement.spacedBy(if (isTvMode) 16.dp else 18.dp)
    ) {
        rowItems.forEachIndexed { colIndex, channel ->
            Box(modifier = Modifier.weight(1f)) {
                ChannelCard(
                    channel = channel,
                    isLockedOverride = lockedChannelIds.contains(channel.id),
                    channelNumber = channelNumberById[channel.id],
                    isTvMode = isTvMode,
                    entranceIndex = rowStartIndex + colIndex,
                    onClick = { onChannelSelected(channel) }
                )
            }
        }
        val emptySlots = (columnsPerRow - rowItems.size).coerceAtLeast(0)
        repeat(emptySlots) {
            Spacer(modifier = Modifier.weight(1f))
        }
    }
}

@Composable
private fun NetflixSectionHeader(
    title: String,
    actionText: String = "See All",
    showArrow: Boolean = true,
    onActionClick: () -> Unit,
    onRefreshClick: (() -> Unit)? = null,
    isRefreshing: Boolean = false,
    isTvDevice: Boolean = false
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                horizontal = if (isTvDevice) 24.dp else 18.dp,
                vertical = if (isTvDevice) 8.dp else 10.dp
            ),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.weight(1f)
        ) {
            Box(
                modifier = Modifier
                    .width(4.dp)
                    .height(22.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(NeliLogoVerticalBarBrush)
            )
            Text(
                text = title,
                color = Color.White,
                fontSize = if (isTvDevice) 20.sp else 19.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = (-0.3).sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (onRefreshClick != null) {
                Box(
                    modifier = Modifier
                        .size(if (isTvDevice) 36.dp else 32.dp)
                        .clip(CircleShape)
                        .background(if (isTvDevice) Color(0xFF101522) else Color.Transparent)
                        .then(
                            if (isTvDevice) {
                                Modifier
                                    .border(1.dp, Color.White.copy(alpha = 0.16f), CircleShape)
                                    .tvGeminiFocusable(
                                        shape = CircleShape,
                                        focusScale = 1.06f,
                                        onClick = onRefreshClick
                                    )
                            } else {
                                Modifier
                            }
                        )
                        .clickable(onClick = onRefreshClick)
                        .testTag("refresh_live_tv_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = "Refresh Live TV",
                        tint = if (isRefreshing) NeliNeonCyan else Color(0xFFCBD5E1),
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            if (actionText.isNotBlank()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .then(
                            if (isTvDevice && showArrow) {
                                Modifier.tvGeminiFocusable(
                                    shape = RoundedCornerShape(8.dp),
                                    focusScale = 1.04f,
                                    onClick = onActionClick
                                )
                            } else {
                                Modifier
                            }
                        )
                        .clickable(enabled = showArrow, onClick = onActionClick)
                        .padding(horizontal = 6.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = actionText,
                        color = if (isTvDevice) NeliGenreCyan else Color(0xFFD4D4D8),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold
                    )
                    if (showArrow) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = null,
                            tint = if (isTvDevice) NeliGenreCyan else Color(0xFFD4D4D8),
                            modifier = Modifier.size(17.dp)
                        )
                    }
                }
            }
        }
    }
}

private fun splitHeroDisplayTitle(channelName: String): Pair<String, String> {
    val cleaned = channelName.trim()
    val parts = cleaned.split(Regex("\\s+")).filter { it.isNotBlank() }
    return when {
        parts.size >= 2 -> parts.first() to parts.drop(1).joinToString(" ")
        cleaned.isNotBlank() -> cleaned to "Live HD"
        else -> "NeliTv" to "Live"
    }
}

private fun resolveHeroSubtitle(channel: LiveChannel): String {
    val name = channel.name.trim().lowercase()
    return when {
        name == "mutv" -> "MUTV Official Manchester United Live Action & Previews"
        name.contains("sinema") -> "Filamu za Kiswahili & Bongo Movies"
        name.contains("sport") -> "Ligi Kuu & Live Sports HD"
        name.contains("azam one") -> "Habari, Tamthilia & Burudani 24/7"
        name.contains("azam two") -> "Tamthilia Kali & Vipindi Maalum"
        name.contains("wasafi") || name.contains("crown") -> "Muziki, Burudani & Vipindi vya Vijana"
        name == "utv" || name.startsWith("utv ") || name.contains("zbc") -> "Habari za Kitaifa & Vipindi vya Moja kwa Moja"
        channel.description.isNotBlank() -> channel.description
        else -> "Watch ${channel.name} Live 24/7 in HD"
    }
}

internal data class HomeHeroSlide(
    val id: String,
    val channel: LiveChannel,
    val artworkUrl: String,
    val displayTitle: String,
    val subtitle: String,
    val isTvLandscape: Boolean
)

private data class MobileHeroPosterSpec(
    val matchTokens: List<String>,
    val posterUrl: String
)

private val MobileHeroPortraitSpecs: List<MobileHeroPosterSpec> = listOf(
    // Top 10 priority active channels
    MobileHeroPosterSpec(
        matchTokens = listOf("azam one", "azamone"),
        posterUrl = "https://web1.azamtvltd.co.tz/files/MasterChef%20Azam%20ONE%20-%20posterImage.png"
    ),
    MobileHeroPosterSpec(
        matchTokens = listOf("azam two", "azamtwo"),
        posterUrl = "https://web1.azamtvltd.co.tz/files/ORHAN%20-%20Poster%20Image2.png"
    ),
    MobileHeroPosterSpec(
        matchTokens = listOf("sinema zetu", "sinemazetu"),
        posterUrl = "https://web1.azamtvltd.co.tz/files/SinemaZetu.jpg"
    ),
    MobileHeroPosterSpec(
        matchTokens = listOf("azam sports 1", "azam sport 1", "azamsport1"),
        posterUrl = "https://web1.azamtvltd.co.tz/files/Azam%20Sports%201%20HD8b7d42.png"
    ),
    MobileHeroPosterSpec(
        matchTokens = listOf("azam sports 2", "azam sport 2", "azamsport2"),
        posterUrl = "https://web1.azamtvltd.co.tz/files/Azam%20Sports%202%20HD8a9eeb.png"
    ),
    MobileHeroPosterSpec(
        matchTokens = listOf("azam sports 4", "azam sport 4", "azamsport4"),
        posterUrl = "https://web1.azamtvltd.co.tz/files/Azam%20Sports%204%20HD.jpg"
    ),
    MobileHeroPosterSpec(
        matchTokens = listOf("utv"),
        posterUrl = "https://web1.azamtvltd.co.tz/files/UTV9eaf07.png"
    ),
    MobileHeroPosterSpec(
        matchTokens = listOf("zbc 2", "zbc2"),
        posterUrl = "https://web1.azamtvltd.co.tz/files/ZBC%202.png"
    ),
    MobileHeroPosterSpec(
        matchTokens = listOf("bbc news", "bbc world"),
        posterUrl = "https://web1.azamtvltd.co.tz/files/BBCWorldNews_posterImage.png"
    ),
    MobileHeroPosterSpec(
        matchTokens = listOf("espn 7", "espn7", "espn"),
        posterUrl = "https://web1.azamtvltd.co.tz/files/ESPN%20-%20PosterImage.png"
    ),
    // Fallback pool from user's provided 18 posters (excluding Cartoon Network which is not in app catalog)
    MobileHeroPosterSpec(
        matchTokens = listOf("kix"),
        posterUrl = "https://web1.azamtvltd.co.tz/files/KIX.png"
    ),
    MobileHeroPosterSpec(
        matchTokens = listOf("cnn"),
        posterUrl = "https://web1.azamtvltd.co.tz/files/CNNe78ef0.png"
    ),
    MobileHeroPosterSpec(
        matchTokens = listOf("cbeebies", "cbeebabies"),
        posterUrl = "https://web1.azamtvltd.co.tz/files/Cbeebies23d0ad.png"
    ),
    MobileHeroPosterSpec(
        matchTokens = listOf("nina tv", "ninatv"),
        posterUrl = "https://web1.azamtvltd.co.tz/files/Ninatv.png"
    ),
    MobileHeroPosterSpec(
        matchTokens = listOf("colors"),
        posterUrl = "https://web1.azamtvltd.co.tz/files/Colors932bbc.png"
    ),
    MobileHeroPosterSpec(
        matchTokens = listOf("fix & fox", "fix and fox", "fix&fox"),
        posterUrl = "https://web1.azamtvltd.co.tz/files/Fix&Fox.png"
    ),
    MobileHeroPosterSpec(
        matchTokens = listOf("foodies"),
        posterUrl = "https://web1.azamtvltd.co.tz/files/Foodiesa42251.png"
    ),
    MobileHeroPosterSpec(
        matchTokens = listOf("mutv"),
        posterUrl = "https://d2n0069hmnqmmx.cloudfront.net/epgdata/1.0/newchanlogos/512/512/skychb1834.png"
    ),
    MobileHeroPosterSpec(
        matchTokens = listOf("national geo", "nat geo", "wild"),
        posterUrl = "https://web1.azamtvltd.co.tz/files/NationalGeoWild.png"
    )
)

private fun findMatchingLiveChannel(
    channels: List<LiveChannel>,
    tokens: List<String>,
    usedIds: Set<String> = emptySet()
): LiveChannel? {
    for (token in tokens) {
        val exact = channels.firstOrNull { ch ->
            ch.id !in usedIds && ch.name.trim().equals(token, ignoreCase = true)
        }
        if (exact != null) return exact
    }
    for (token in tokens) {
        val compactToken = token.replace(" ", "").lowercase()
        val matched = channels.firstOrNull { ch ->
            if (ch.id in usedIds) return@firstOrNull false
            val lowerName = ch.name.trim().lowercase()
            val compactName = lowerName.replace(" ", "")
            val lowerId = ch.id.trim().lowercase()
            if (token == "utv") {
                // Strictly match UTV only — NEVER match MUTV ("mutv_official_live" contains "utv"!)
                !lowerName.contains("mutv") &&
                    !lowerId.contains("mutv") &&
                    (lowerName == "utv" || lowerName.startsWith("utv ") || lowerId == "d7b415f7-d024-4c7f-a570-653367e8dc5c" || lowerId == "afrozstream:utv" || lowerId == "utv")
            } else if (token == "mutv") {
                lowerName == "mutv" || lowerId == "mutv_official_live" || lowerId == "afrozstream:mutv"
            } else if (token == "wild") {
                lowerName == "wild" || lowerName.contains("nat geo") || lowerName.contains("national geo")
            } else {
                lowerName.contains(token, ignoreCase = true) ||
                    compactName.contains(compactToken) ||
                    lowerId.contains(compactToken)
            }
        }
        if (matched != null) return matched
    }
    return null
}

private fun buildMobilePortraitHeroSlides(allChannels: List<LiveChannel>): List<HomeHeroSlide> {
    if (allChannels.isEmpty()) return emptyList()
    val slides = mutableListOf<HomeHeroSlide>()
    val usedIds = hashSetOf<String>()

    for (spec in MobileHeroPortraitSpecs) {
        if (slides.size >= 10) break
        val channel = findMatchingLiveChannel(allChannels, spec.matchTokens, usedIds) ?: continue
        usedIds += channel.id
        slides += HomeHeroSlide(
            id = "mobile_hero_${channel.id}",
            channel = channel,
            artworkUrl = spec.posterUrl,
            displayTitle = channel.name,
            subtitle = resolveHeroSubtitle(channel),
            isTvLandscape = false
        )
    }

    if (slides.isEmpty()) {
        allChannels.take(8).forEach { ch ->
            slides += HomeHeroSlide(
                id = "mobile_hero_fallback_${ch.id}",
                channel = ch,
                artworkUrl = ChannelRepository.resolveGuaranteedChannelLogoUrl(ch),
                displayTitle = ch.name,
                subtitle = resolveHeroSubtitle(ch),
                isTvLandscape = false
            )
        }
    }
    return slides
}

internal fun buildSmartTvHeroSlides(allChannels: List<LiveChannel>): List<HomeHeroSlide> {
    if (allChannels.isEmpty()) return emptyList()
    val azamOne = findMatchingLiveChannel(allChannels, listOf("azam one", "azamone"))
    val azamTwo = findMatchingLiveChannel(allChannels, listOf("azam two", "azamtwo"))
    val sinemaZetu = findMatchingLiveChannel(allChannels, listOf("sinema zetu", "sinemazetu"))
    val utv = findMatchingLiveChannel(allChannels, listOf("utv"))
    val zbc2 = findMatchingLiveChannel(allChannels, listOf("zbc 2", "zbc2"))
    val bbcNews = findMatchingLiveChannel(allChannels, listOf("bbc news", "bbc world"))

    val slides = mutableListOf<HomeHeroSlide>()
    val featuredChannelIds = hashSetOf<String>()

    if (azamOne != null) {
        featuredChannelIds += azamOne.id
        slides += HomeHeroSlide(
            id = "tv_azam_one_jack_ryan",
            channel = azamOne,
            artworkUrl = "https://web1.azamtvltd.co.tz/files/Jack%20Ryan%20-%20AzamTV%20Website%20-%20Generic%20(Swahili).jpg",
            displayTitle = "Azam One • Jack Ryan",
            subtitle = "Action Thriller Drama (Swahili) • Live HD on Azam One",
            isTvLandscape = true
        )
        slides += HomeHeroSlide(
            id = "tv_azam_one_aurora",
            channel = azamOne,
            artworkUrl = "https://web1.azamtvltd.co.tz/files/Aurora%20-%20AzamTV%20Website%20-%20Generic%20(Swahili).jpg",
            displayTitle = "Azam One • Aurora",
            subtitle = "Hit Drama Series (Swahili) • Streaming Live on Azam One",
            isTvLandscape = true
        )
    }
    if (azamTwo != null) {
        featuredChannelIds += azamTwo.id
        slides += HomeHeroSlide(
            id = "tv_azam_two_layl",
            channel = azamTwo,
            artworkUrl = "https://web1.azamtvltd.co.tz/files/LAYL.jpg",
            displayTitle = "Azam Two • LAYL",
            subtitle = "Featured Primetime Drama • Live HD on Azam Two",
            isTvLandscape = true
        )
        slides += HomeHeroSlide(
            id = "tv_azam_two_sultan",
            channel = azamTwo,
            artworkUrl = "https://web1.azamtvltd.co.tz/files/sultan.jpg",
            displayTitle = "Azam Two • Sultan",
            subtitle = "Epic Historical Series • Streaming Live on Azam Two",
            isTvLandscape = true
        )
    }
    if (sinemaZetu != null) {
        featuredChannelIds += sinemaZetu.id
        slides += HomeHeroSlide(
            id = "tv_sinema_zetu_live",
            channel = sinemaZetu,
            artworkUrl = "https://web1.azamtvltd.co.tz/files/SinemaZetu.jpg",
            displayTitle = "Sinema Zetu • Live Cinema",
            subtitle = "Non-Stop Swahili Movies & Bongo Classics 24/7 in HD",
            isTvLandscape = false
        )
    }
    if (azamOne != null) {
        slides += HomeHeroSlide(
            id = "tv_azam_one_old_man",
            channel = azamOne,
            artworkUrl = "https://web1.azamtvltd.co.tz/files/The%20Old%20Man%20-%20AzamTV%20Website%20-%20Generic%20(Swahili).jpg",
            displayTitle = "Azam One • The Old Man",
            subtitle = "Suspense Thriller Series (Swahili) • Live HD on Azam One",
            isTvLandscape = true
        )
    }
    if (utv != null) {
        featuredChannelIds += utv.id
        slides += HomeHeroSlide(
            id = "tv_utv_live",
            channel = utv,
            artworkUrl = "https://web1.azamtvltd.co.tz/files/UTV9eaf07.png",
            displayTitle = "UTV • Breaking News",
            subtitle = "Live Tanzania News, Talk Shows & Current Affairs 24/7",
            isTvLandscape = false
        )
    }
    if (zbc2 != null) {
        featuredChannelIds += zbc2.id
        slides += HomeHeroSlide(
            id = "tv_zbc2_live",
            channel = zbc2,
            artworkUrl = "https://web1.azamtvltd.co.tz/files/ZBC%202.png",
            displayTitle = "ZBC 2 • Live Broadcast",
            subtitle = "Entertainment, Culture & Live Broadcasts from Zanzibar",
            isTvLandscape = false
        )
    }
    if (bbcNews != null) {
        featuredChannelIds += bbcNews.id
        slides += HomeHeroSlide(
            id = "tv_bbc_news_live",
            channel = bbcNews,
            artworkUrl = "https://web1.azamtvltd.co.tz/files/BBCWorldNews_posterImage.png",
            displayTitle = "BBC World News • Live",
            subtitle = "24/7 International Breaking News & Global Coverage in HD",
            isTvLandscape = false
        )
    }

    // Ensure at least 6 rich slides even if specific named channels aren't present in a custom catalog
    if (slides.size < 6) {
        for (channel in allChannels) {
            if (slides.size >= 8) break
            if (channel.id in featuredChannelIds) continue
            featuredChannelIds += channel.id
            slides += HomeHeroSlide(
                id = "tv_live_extra_${channel.id}",
                channel = channel,
                artworkUrl = ChannelRepository.resolveGuaranteedChannelLogoUrl(channel),
                displayTitle = channel.name,
                subtitle = resolveHeroSubtitle(channel),
                isTvLandscape = false
            )
        }
    }

    return slides.take(8)
}

/**
 * Pure Channel Hero Banner Carousel:
 * - Mobile: Displays best 10 active channel portrait posters seamlessly blended into the dark background
 *   on the right side (NO boxed/embedded frame!) + lowered [N] NeliTv brand header below status bar.
 * - Smart TV: Displays 6 full-bleed widescreen Azam One & Azam Two show banners with smooth D-pad CTA.
 */
@Composable
private fun LiveTvHeroBanner(
    heroSlides: List<HomeHeroSlide>,
    topInset: androidx.compose.ui.unit.Dp,
    showFloatingTopChrome: Boolean,
    isTvDevice: Boolean,
    isScreenActive: Boolean = true,
    selectedCountry: com.example.model.WorldCountryEntry = com.example.model.WorldCountriesDirectory.ALL_NATIONS,
    isLoadingCountry: Boolean = false,
    onOpenLiveTvSearch: () -> Unit = {},
    onOpenCountryDirectory: () -> Unit = {},
    onPlayChannel: (LiveChannel) -> Unit
) {
    val pagerState = rememberPagerState(pageCount = { heroSlides.size })
    val coroutineScope = rememberCoroutineScope()
    val screenProfile = rememberNeliScreenProfile()

    LaunchedEffect(heroSlides.size, isScreenActive) {
        if (isScreenActive && heroSlides.size > 1) {
            while (true) {
                delay(5500)
                if (!pagerState.isScrollInProgress) {
                    val next = (pagerState.currentPage + 1) % heroSlides.size
                    pagerState.animateScrollToPage(next)
                }
            }
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("azam_priority_hero_slider")
    ) {
        val isTablet = maxWidth >= 600.dp || screenProfile.isTabletOrFoldable
        val isNarrow = maxWidth < 365.dp || screenProfile.isSmallPhone
        val heroHeight = when {
            isTvDevice -> 370.dp
            isTablet -> 390.dp
            isNarrow -> 356.dp
            else -> 386.dp
        }

        Column(modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(heroHeight)
            ) {
                HorizontalPager(
                    state = pagerState,
                    beyondViewportPageCount = 1,
                    modifier = Modifier.fillMaxSize()
                ) { page ->
                    val slide = heroSlides[page]
                    val channel = slide.channel
                    val context = LocalContext.current
                    val palette = remember(channel.id, channel.name, channel.categories) {
                        com.example.ui.components.resolveChannelGlowPalette(channel)
                    }
                    val fallbackLogo = remember(channel.id, channel.name) {
                        ChannelRepository.resolveGuaranteedChannelLogoUrl(channel)
                    }
                    var activeArtworkUrl by remember(slide.id, channel.id, slide.artworkUrl) {
                        mutableStateOf(slide.artworkUrl.ifBlank { fallbackLogo })
                    }
                    var isArtworkFailed by remember(slide.id, channel.id, activeArtworkUrl) {
                        mutableStateOf(activeArtworkUrl.isBlank())
                    }
                    val (titleLineOne, titleLineTwo) = remember(slide.displayTitle) {
                        if (slide.displayTitle.contains("•")) {
                            val parts = slide.displayTitle.split("•", limit = 2)
                            parts[0].trim() to parts.getOrElse(1) { "" }.trim()
                        } else {
                            splitHeroDisplayTitle(slide.displayTitle)
                        }
                    }

                    val artworkRequest = remember(slide.id, activeArtworkUrl, slide.isTvLandscape) {
                        ImageRequest.Builder(context)
                            .data(activeArtworkUrl.ifBlank { null })
                            .addHeader(
                                "User-Agent",
                                "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"
                            )
                            .apply {
                                if (slide.isTvLandscape) {
                                    size(1280, 720)
                                } else {
                                    size(640, 860)
                                }
                            }
                            .memoryCachePolicy(CachePolicy.ENABLED)
                            .diskCachePolicy(CachePolicy.ENABLED)
                            .crossfade(false)
                            .build()
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color(0xFF000000))
                            .clickable { onPlayChannel(channel) }
                    ) {
                        if (slide.isTvLandscape) {
                            // SMART TV: Full-bleed 16:9 widescreen show banner artwork
                            if (!isArtworkFailed && activeArtworkUrl.isNotBlank()) {
                                AsyncImage(
                                    model = artworkRequest,
                                    contentDescription = "${slide.displayTitle} TV banner",
                                    contentScale = ContentScale.Crop,
                                    alignment = Alignment.Center,
                                    onSuccess = { isArtworkFailed = false },
                                    onError = {
                                        if (activeArtworkUrl != fallbackLogo && fallbackLogo.isNotBlank()) {
                                            activeArtworkUrl = fallbackLogo
                                        } else {
                                            isArtworkFailed = true
                                        }
                                    },
                                    modifier = Modifier.fillMaxSize()
                                )
                            } else {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(
                                            Brush.linearGradient(
                                                colors = listOf(palette.primaryGlow, palette.secondaryGlow, Color(0xFF000000))
                                            )
                                        )
                                )
                            }

                            // TV Horizontal cinematic left scrim for razor-sharp typography readability
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(
                                        Brush.horizontalGradient(
                                            0.0f to Color(0xF2000000),
                                            0.34f to Color(0xB8000000),
                                            0.58f to Color(0x38000000),
                                            1.0f to Color.Transparent
                                        )
                                    )
                            )
                        } else {
                            // MOBILE PHONE: Seamless portrait channel poster blended into the right hero background
                            // (NO embedded card box, NO hard edge border — fades naturally into pure OLED black)
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(
                                        Brush.linearGradient(
                                            colors = listOf(
                                                Color(0xFF000000),
                                                palette.primaryGlow.copy(alpha = 0.42f),
                                                palette.secondaryGlow.copy(alpha = 0.25f)
                                            ),
                                            start = Offset(0f, 0f),
                                            end = Offset(900f, 700f)
                                        )
                                    )
                            )

                            if (!isArtworkFailed && activeArtworkUrl.isNotBlank()) {
                                AsyncImage(
                                    model = artworkRequest,
                                    contentDescription = "${channel.name} portrait hero artwork",
                                    contentScale = ContentScale.Crop,
                                    alignment = Alignment.TopCenter,
                                    onSuccess = { isArtworkFailed = false },
                                    onError = {
                                        if (activeArtworkUrl != fallbackLogo && fallbackLogo.isNotBlank()) {
                                            activeArtworkUrl = fallbackLogo
                                        } else {
                                            isArtworkFailed = true
                                        }
                                    },
                                    modifier = Modifier
                                        .align(Alignment.CenterEnd)
                                        .fillMaxWidth(if (isTablet) 0.62f else 0.72f)
                                        .fillMaxHeight()
                                )
                            }

                            // Seamless horizontal fade merging portrait artwork smoothly into pure #000000 on left
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(
                                        Brush.horizontalGradient(
                                            0.0f to Color(0xFF000000),
                                            0.28f to Color(0xEE000000),
                                            0.46f to Color(0x99000000),
                                            0.66f to Color(0x28000000),
                                            1.0f to Color.Transparent
                                        )
                                    )
                            )
                        }

                        // Top & bottom OLED fade into #000000 so header and channel grid connect seamlessly
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.verticalGradient(
                                        0.0f to Color(0x99000000),
                                        0.24f to Color.Transparent,
                                        0.68f to Color(0x4D000000),
                                        0.88f to Color(0xDD000000),
                                        1.0f to Color(0xFF000000)
                                    )
                                )
                        )

                        // Left-aligned Channel Title, Subtitle & Watch Live CTA
                        Column(
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .fillMaxWidth(if (isTvDevice) 0.54f else if (isTablet) 0.56f else 0.64f)
                                .padding(start = 20.dp, end = 8.dp, bottom = 22.dp),
                            verticalArrangement = Arrangement.spacedBy(7.dp)
                        ) {
                            LiveIndicatorBadge()

                            Column(verticalArrangement = Arrangement.spacedBy((-4).dp)) {
                                Text(
                                    text = titleLineOne,
                                    color = Color.White,
                                    fontSize = if (isTvDevice || isTablet) 36.sp else if (isNarrow) 27.sp else 31.sp,
                                    lineHeight = if (isTvDevice || isTablet) 38.sp else if (isNarrow) 29.sp else 33.sp,
                                    fontWeight = FontWeight.Black,
                                    letterSpacing = (-0.9).sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (titleLineTwo.isNotBlank()) {
                                    Text(
                                        text = titleLineTwo,
                                        style = TextStyle(
                                            brush = NeliLogoGradientBrush,
                                            fontSize = if (isTvDevice || isTablet) 36.sp else if (isNarrow) 27.sp else 31.sp,
                                            lineHeight = if (isTvDevice || isTablet) 38.sp else if (isNarrow) 29.sp else 33.sp,
                                            fontWeight = FontWeight.Black,
                                            letterSpacing = (-0.8).sp
                                        ),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }

                            Text(
                                text = slide.subtitle,
                                color = Color(0xFFE4E4E7),
                                fontSize = if (isNarrow) 12.sp else 13.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )

                            Spacer(modifier = Modifier.height(4.dp))

                            Row(
                                modifier = Modifier
                                    .tvGeminiFocusable(
                                        shape = RoundedCornerShape(28.dp),
                                        focusScale = 1.08f,
                                        borderWidth = 2.dp,
                                        onClick = { onPlayChannel(channel) }
                                    )
                                    .clip(RoundedCornerShape(28.dp))
                                    .background(NeliLogoButtonBrush)
                                    .clickable { onPlayChannel(channel) }
                                    .padding(horizontal = 20.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(7.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.PlayArrow,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(19.dp)
                                )
                                Text(
                                    text = "Watch Live Now",
                                    color = Color.White,
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }
                }

                // Graceful 60fps Flying Birds gliding across the Live TV Hero sky canopy
                com.example.ui.components.NeliFlyingBirdsSkyOverlay(
                    isActive = isScreenActive,
                    isLightMode = NeliThemeManager.isLightMode,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .height(165.dp)
                )

                // Floating Top Brand Lockup + Dedicated Live TV Search & World Globe Country Picker
                if (showFloatingTopChrome) {
                    Row(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .fillMaxWidth()
                            .padding(top = topInset, start = 18.dp, end = 14.dp)
                            .testTag("top_nav_bar"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            val homeCelebrationState by com.example.celebration.NeliCelebrationEngine.state.collectAsState()
                            com.example.celebration.NeliDynamicBrandLogo(
                                size = 38.dp,
                                themeId = homeCelebrationState.effectiveLogoId,
                                cornerRadius = 10.dp,
                                contentDescription = "Neliplay Logo",
                                modifier = Modifier.testTag("header_brand_logo")
                            )

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.testTag("header_brand_name")
                            ) {
                                Text(
                                    text = "Neli",
                                    color = Color.White,
                                    fontSize = 22.sp,
                                    fontWeight = FontWeight.Black,
                                    letterSpacing = (-0.5).sp
                                )
                                Text(
                                    text = "play",
                                    style = TextStyle(
                                        brush = NeliLogoGradientBrush,
                                        fontSize = 22.sp,
                                        fontWeight = FontWeight.Black,
                                        letterSpacing = (-0.5).sp
                                    )
                                )
                            }
                        }

                        com.example.ui.components.LiveTvHeaderControls(
                            selectedCountry = selectedCountry,
                            isLoadingCountry = isLoadingCountry,
                            onOpenLiveTvSearch = onOpenLiveTvSearch,
                            onOpenCountryDirectory = onOpenCountryDirectory
                        )
                    }
                }
            }

            // Centered Pagination Dot Strip directly beneath the Hero (clean swipeable slider without arrow buttons)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF000000))
                    .padding(top = 6.dp, bottom = 8.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                val dotCount = minOf(heroSlides.size, 10)
                for (i in 0 until dotCount) {
                    val isSelected = pagerState.currentPage == i
                    Box(
                        modifier = Modifier
                            .padding(horizontal = 3.5.dp)
                            .height(6.dp)
                            .width(if (isSelected) 18.dp else 6.dp)
                            .clip(CircleShape)
                            .then(
                                if (isSelected) {
                                    Modifier.background(NeliLogoGradientBrush)
                                } else {
                                    Modifier.background(Color(0xFF4A4A4A))
                                }
                            )
                            .clickable {
                                coroutineScope.launch {
                                    pagerState.animateScrollToPage(i)
                                }
                            }
                            .testTag("hero_slider_dot_$i")
                    )
                }
            }
        }
    }
}

/**
 * Smart TV Flagship Live TV Hero Slider:
 * - Engineered for 10-foot Android TV viewing (262dp cinema height so category pills and channel grid
 *   remain visible above the fold on 1080p TVs).
 * - Crisp widescreen show banners + seamless blended poster/glow fallback with channel logo badge.
 * - D-Pad focus-aware auto-advance (pauses cleanly while focused) + Prev/Next remote arrows + CH badge.
 */
@Composable
private fun SmartTvLiveHeroSlider(
    heroSlides: List<HomeHeroSlide>,
    channelNumberById: Map<String, Int>,
    onPlayChannel: (LiveChannel) -> Unit
) {
    if (heroSlides.isEmpty()) return
    val pagerState = rememberPagerState(pageCount = { heroSlides.size })
    val coroutineScope = rememberCoroutineScope()
    val context = LocalContext.current
    var isSliderFocused by remember { mutableStateOf(false) }

    LaunchedEffect(heroSlides.size, isSliderFocused) {
        if (heroSlides.size > 1 && !isSliderFocused) {
            while (true) {
                delay(6_500L)
                if (!pagerState.isScrollInProgress && !isSliderFocused) {
                    val next = (pagerState.currentPage + 1) % heroSlides.size
                    pagerState.animateScrollToPage(next)
                }
            }
        }
    }

    val cardShape = RoundedCornerShape(20.dp)
    val slideBorderBrush = remember {
        Brush.linearGradient(
            colors = listOf(
                Color(0x66FF0080),
                Color(0x33FFFFFF),
                Color(0x6600E5FF)
            )
        )
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 24.dp, end = 24.dp, top = 6.dp, bottom = 6.dp)
            .onFocusChanged { isSliderFocused = it.hasFocus }
            .testTag("smart_tv_live_hero_slider")
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(262.dp)
                .clip(cardShape)
                .background(Color(0xFF060913))
                .border(1.2.dp, slideBorderBrush, cardShape)
        ) {
            HorizontalPager(
                state = pagerState,
                beyondViewportPageCount = 1,
                modifier = Modifier.fillMaxSize()
            ) { page ->
                val slide = heroSlides[page]
                val channel = slide.channel
                val channelNumber = channelNumberById[channel.id]
                val palette = remember(channel.id, channel.name, channel.categories) {
                    com.example.ui.components.resolveChannelGlowPalette(channel)
                }
                val fallbackLogo = remember(channel.id, channel.name) {
                    ChannelRepository.resolveGuaranteedChannelLogoUrl(channel)
                }
                var activeArtworkUrl by remember(slide.id, slide.artworkUrl) {
                    mutableStateOf(slide.artworkUrl)
                }
                var isArtworkFailed by remember(slide.id, activeArtworkUrl) {
                    mutableStateOf(activeArtworkUrl.isBlank())
                }
                val (titleLineOne, titleLineTwo) = remember(slide.displayTitle) {
                    if (slide.displayTitle.contains("•")) {
                        val parts = slide.displayTitle.split("•", limit = 2)
                        parts[0].trim() to parts.getOrElse(1) { "" }.trim()
                    } else {
                        splitHeroDisplayTitle(slide.displayTitle)
                    }
                }
                val categoryLabel = remember(channel.category, channel.categories) {
                    channel.category.trim()
                        .ifBlank { channel.categories.firstOrNull { it.isNotBlank() }.orEmpty() }
                        .ifBlank { "Live TV" }
                }

                val artworkRequest = remember(slide.id, activeArtworkUrl, slide.isTvLandscape) {
                    ImageRequest.Builder(context)
                        .data(activeArtworkUrl.ifBlank { null })
                        .addHeader(
                            "User-Agent",
                            "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"
                        )
                        .size(1280, 720)
                        .memoryCachePolicy(CachePolicy.ENABLED)
                        .diskCachePolicy(CachePolicy.ENABLED)
                        .crossfade(true)
                        .build()
                }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.linearGradient(
                                colors = listOf(
                                    Color(0xFF060913),
                                    palette.primaryGlow.copy(alpha = 0.42f),
                                    palette.secondaryGlow.copy(alpha = 0.24f)
                                ),
                                start = Offset(0f, 0f),
                                end = Offset(1100f, 520f)
                            )
                        )
                ) {
                    if (slide.isTvLandscape) {
                        if (!isArtworkFailed && activeArtworkUrl.isNotBlank()) {
                            AsyncImage(
                                model = artworkRequest,
                                contentDescription = "${slide.displayTitle} Live TV banner",
                                contentScale = ContentScale.Crop,
                                alignment = Alignment.Center,
                                onSuccess = { isArtworkFailed = false },
                                onError = {
                                    if (activeArtworkUrl != fallbackLogo && fallbackLogo.isNotBlank()) {
                                        activeArtworkUrl = fallbackLogo
                                    } else {
                                        isArtworkFailed = true
                                    }
                                },
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    } else {
                        // Portrait / channel artwork framed cleanly on the right side so it never stretches or crops awkwardly
                        if (!isArtworkFailed && activeArtworkUrl.isNotBlank()) {
                            AsyncImage(
                                model = artworkRequest,
                                contentDescription = "${channel.name} Live TV artwork",
                                contentScale = ContentScale.Crop,
                                alignment = Alignment.TopCenter,
                                onSuccess = { isArtworkFailed = false },
                                onError = {
                                    if (activeArtworkUrl != fallbackLogo && fallbackLogo.isNotBlank()) {
                                        activeArtworkUrl = fallbackLogo
                                    } else {
                                        isArtworkFailed = true
                                    }
                                },
                                modifier = Modifier
                                    .align(Alignment.CenterEnd)
                                    .fillMaxWidth(0.56f)
                                    .fillMaxHeight()
                            )
                        }
                    }

                    // Cinematic OLED horizontal scrim for crisp 10-foot legibility on left
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.horizontalGradient(
                                    0.0f to Color(0xF705070E),
                                    0.38f to Color(0xE005070E),
                                    0.58f to Color(0x8805070E),
                                    0.78f to Color(0x2605070E),
                                    1.0f to Color.Transparent
                                )
                            )
                    )

                    // Subtle bottom scrim for polished grounding
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    0.0f to Color(0x4005070E),
                                    0.55f to Color.Transparent,
                                    1.0f to Color(0xCC05070E)
                                )
                            )
                    )

                    // Left Info Column: Live Badges, 2-Tone Title, Description & Watch Live CTA
                    Column(
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .fillMaxWidth(0.62f)
                            .padding(start = 28.dp, end = 16.dp, top = 18.dp, bottom = 18.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            LiveIndicatorBadge()

                            if (channelNumber != null && channelNumber > 0) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(Color(0xDD080D1B))
                                        .border(1.dp, NeliGenreCyan.copy(alpha = 0.7f), RoundedCornerShape(6.dp))
                                        .padding(horizontal = 8.dp, vertical = 2.5.dp)
                                ) {
                                    Text(
                                        text = "CH ${channelNumber.toString().padStart(2, '0')}",
                                        color = NeliGenreCyan,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Black,
                                        letterSpacing = 0.6.sp
                                    )
                                }
                            }

                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(Color.White.copy(alpha = 0.12f))
                                    .padding(horizontal = 8.dp, vertical = 2.5.dp)
                            ) {
                                Text(
                                    text = "$categoryLabel • HD",
                                    color = Color(0xFFE2E8F0),
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = titleLineOne,
                                color = Color.White,
                                fontSize = 27.sp,
                                fontWeight = FontWeight.Black,
                                letterSpacing = (-0.6).sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (titleLineTwo.isNotBlank()) {
                                Text(
                                    text = titleLineTwo,
                                    style = TextStyle(
                                        brush = NeliLogoGradientBrush,
                                        fontSize = 27.sp,
                                        fontWeight = FontWeight.Black,
                                        letterSpacing = (-0.5).sp
                                    ),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        Text(
                            text = slide.subtitle,
                            color = Color(0xFFD4D8E4),
                            fontSize = 13.sp,
                            lineHeight = 18.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )

                        Spacer(modifier = Modifier.height(2.dp))

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .tvPlayerControlFocus(
                                        shape = RoundedCornerShape(24.dp),
                                        focusScale = 1.05f,
                                        borderWidth = 2.2.dp,
                                        onClick = { onPlayChannel(channel) }
                                    )
                                    .clip(RoundedCornerShape(24.dp))
                                    .background(NeliLogoButtonBrush)
                                    .clickable { onPlayChannel(channel) }
                                    .padding(horizontal = 22.dp, vertical = 10.dp)
                                    .testTag("tv_live_hero_watch_btn_$page"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(7.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.PlayArrow,
                                    contentDescription = "Watch ${channel.name} Live",
                                    tint = Color.White,
                                    modifier = Modifier.size(19.dp)
                                )
                                Text(
                                    text = "Watch Live Now",
                                    color = Color.White,
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }

                            if (channelNumber != null && channelNumber > 0) {
                                Text(
                                    text = "Press OK to tune in",
                                    color = Color(0xFF94A3B8),
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1
                                )
                            }
                        }
                    }

                    // Bottom-right crisp channel logo pill badge for instant station identity
                    if (fallbackLogo.isNotBlank()) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(end = 18.dp, bottom = 16.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color(0xCC060913))
                                .border(1.dp, Color.White.copy(alpha = 0.2f), RoundedCornerShape(12.dp))
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                AsyncImage(
                                    model = ImageRequest.Builder(context)
                                        .data(fallbackLogo)
                                        .size(96, 96)
                                        .crossfade(false)
                                        .build(),
                                    contentDescription = "${channel.name} logo",
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier
                                        .size(26.dp)
                                        .clip(RoundedCornerShape(6.dp))
                                )
                                Text(
                                    text = channel.name,
                                    color = Color.White,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }

            // Top-Right Slide Counter + D-Pad Prev / Next Arrows
            if (heroSlides.size > 1) {
                Row(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color(0xB8060913))
                            .border(1.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(14.dp))
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                    ) {
                        Text(
                            text = "${pagerState.currentPage + 1} / ${heroSlides.size}",
                            color = Color(0xFFE2E8F0),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(Color(0xB8060913))
                            .border(1.dp, Color.White.copy(alpha = 0.26f), CircleShape)
                            .tvGeminiFocusable(
                                shape = CircleShape,
                                focusScale = 1.06f,
                                onClick = {
                                    coroutineScope.launch {
                                        val prev = (pagerState.currentPage - 1 + heroSlides.size) % heroSlides.size
                                        pagerState.animateScrollToPage(prev)
                                    }
                                }
                            )
                            .clickable {
                                coroutineScope.launch {
                                    val prev = (pagerState.currentPage - 1 + heroSlides.size) % heroSlides.size
                                    pagerState.animateScrollToPage(prev)
                                }
                            }
                            .testTag("tv_live_hero_prev_btn"),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                            contentDescription = "Previous Live Channel",
                            tint = Color.White,
                            modifier = Modifier.size(22.dp)
                        )
                    }

                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(Color(0xB8060913))
                            .border(1.dp, Color.White.copy(alpha = 0.26f), CircleShape)
                            .tvGeminiFocusable(
                                shape = CircleShape,
                                focusScale = 1.06f,
                                onClick = {
                                    coroutineScope.launch {
                                        val next = (pagerState.currentPage + 1) % heroSlides.size
                                        pagerState.animateScrollToPage(next)
                                    }
                                }
                            )
                            .clickable {
                                coroutineScope.launch {
                                    val next = (pagerState.currentPage + 1) % heroSlides.size
                                    pagerState.animateScrollToPage(next)
                                }
                            }
                            .testTag("tv_live_hero_next_btn"),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = "Next Live Channel",
                            tint = Color.White,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }
        }

        // Centered neon pill indicators directly beneath the TV Live Hero frame
        if (heroSlides.size > 1) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                for (i in heroSlides.indices) {
                    val isSelected = pagerState.currentPage == i
                    Box(
                        modifier = Modifier
                            .padding(horizontal = 4.dp)
                            .height(6.dp)
                            .width(if (isSelected) 24.dp else 7.dp)
                            .clip(CircleShape)
                            .then(
                                if (isSelected) Modifier.background(NeliLogoGradientBrush)
                                else Modifier.background(Color(0xFF475569))
                            )
                            .clickable {
                                coroutineScope.launch {
                                    pagerState.animateScrollToPage(i)
                                }
                            }
                            .testTag("tv_live_hero_dot_$i")
                    )
                }
            }
        }
    }
}

