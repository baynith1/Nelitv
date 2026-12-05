package com.example.ui.screens

import android.app.Activity
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import com.example.ads.AdMobBannerAd
import com.example.ads.AdMobNativeCardAd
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
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.layout.ContentScale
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
import com.example.ui.components.NeliBottomBar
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
import com.example.ui.tv.NeliTvDetector
import com.example.ui.tv.NeliTvSideNavigationRail
import com.example.ui.tv.NeliTvTopBar
import com.example.ui.tv.tvGeminiFocusable
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun HomeScreen(
    onChannelSelected: (LiveChannel) -> Unit,
    modifier: Modifier = Modifier,
    neliViewModel: NeliViewModel = viewModel(),
    initialShowPremium: Boolean = false,
    onConsumeInitialShowPremium: () -> Unit = {},
    onOpenNeliAi: () -> Unit = {},
    externalTvVoiceSearchTick: Int = 0
) {
    val context = LocalContext.current
    val isTvDevice = remember(context, NeliThemeManager.forceTvMode) {
        NeliTvDetector.isTelevision(context)
    }
    val isOfflineMode by neliViewModel.isOfflineMode.collectAsState()
    val selectedTab by neliViewModel.selectedTab.collectAsState()

    // Android Smart TV is 100% free with no Account/Login/Premium screen
    LaunchedEffect(isTvDevice, selectedTab) {
        if (isTvDevice && selectedTab == BottomNavTab.ACCOUNT) {
            neliViewModel.selectTab(BottomNavTab.HOME)
        }
    }

    var searchQuery by rememberSaveable { mutableStateOf("") }
    val selectedLiveCategory by neliViewModel.selectedLiveCategory.collectAsState()
    var selectedDiscoveryFilter by rememberSaveable { mutableStateOf("All") }
    var selectedSearchCategory by rememberSaveable { mutableStateOf("All") }
    var isSearchOpen by rememberSaveable { mutableStateOf(false) }
    var tvVoiceSearchTriggerTick by remember { mutableStateOf(0) }

    LaunchedEffect(externalTvVoiceSearchTick) {
        if (externalTvVoiceSearchTick > 0 && isTvDevice) {
            isSearchOpen = false
            neliViewModel.selectTab(BottomNavTab.SEARCH)
            tvVoiceSearchTriggerTick += 1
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
    val googleFallbackMessage by neliViewModel.googleFallbackMessage.collectAsState()
    val isAuthLoading by neliViewModel.isAuthLoading.collectAsState()
    val showGoogleSignInSheet by neliViewModel.showGoogleSignInSheet.collectAsState()
    val savedGoogleAccounts by neliViewModel.savedGoogleAccounts.collectAsState()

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

    // Continuously evaluate subscription status & expiry in real time (every 1s) so channels stay unlocked while active,
    // lock immediately when subscription expires, and unlock immediately when payment succeeds.
    LaunchedEffect(subState.isVerified, subState.expiresAtMs, lockAllForFree, lockedChannelIds) {
        NeliSubscriptionManager.expireSubscriptionIfNeeded(context)
        if (subState.isVerified && subState.expiresAtMs > 0L) {
            while (true) {
                val remaining = subState.expiresAtMs - System.currentTimeMillis()
                if (remaining <= 0L) {
                    NeliSubscriptionManager.expireSubscriptionIfNeeded(context)
                    break
                }
                delay(minOf(remaining + 100L, 1_000L).coerceAtLeast(250L))
                NeliSubscriptionManager.expireSubscriptionIfNeeded(context)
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
                    val activity = com.example.data.AuthenticationRepository.findActivity(context)
                    if (activity != null && !isLocalOfflineFile && !NeliTvDetector.isTelevision(context)) {
                        NeliAdManager.showChannelOpeningAd(activity, ch.name, ch.id) {
                            onChannelSelected(ch)
                        }
                    } else {
                        onChannelSelected(ch)
                    }
                }
            }
        }
    }

    val selectedMedia = remember(selectedMediaId, mediaCatalog) {
        val id = selectedMediaId ?: return@remember null
        mediaCatalog.find { it.id == id } ?: MediaContentRepository.getMediaById(id)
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

    // Sync active VIP subscription from Supabase across all devices on launch/account change
    LaunchedEffect(subState.phoneNumber, currentUser?.email) {
        if (NeliSubscriptionManager.isNumberManuallyRemoved(context)) return@LaunchedEffect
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

    if (showPremiumPage && !isTvDevice) {
        NeliNewPremiumScreen(
            currentUser = currentUser,
            onBackToHome = {
                showPremiumPage = false
                isSearchOpen = false
                neliViewModel.selectTab(BottomNavTab.HOME)
            },
            modifier = modifier.fillMaxSize()
        )
        return
    }

    // Handle back button:
    // - From MediaDetailScreen -> return to Discovery
    // - From open search or non-Home tab -> return to Homepage
    BackHandler(enabled = selectedMedia != null || isSearchOpen || selectedTab != BottomNavTab.HOME) {
        if (selectedMedia != null) {
            neliViewModel.navigateBackFromMediaDetails()
        } else if (isSearchOpen) {
            isSearchOpen = false
            searchQuery = ""
        } else {
            neliViewModel.selectTab(BottomNavTab.HOME)
        }
    }

    if (selectedMedia != null) {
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
        Box(modifier = modifier.fillMaxSize()) {
            MediaDetailScreen(
                media = selectedMedia,
                episodes = seriesEpisodes,
                recommendedMedia = recommended,
                isInWatchlist = watchlistIds.contains(selectedMedia.id),
                isDownloaded = downloadedIds.contains(selectedMedia.id),
                downloadedIds = downloadedIds,
                downloadProgress = downloadProgress,
                downloadBannerMessage = downloadBannerMessage,
                onBack = { neliViewModel.navigateBackFromMediaDetails() },
                onPlayChannel = { playable ->
                    val resolvedChannel = OfflineDownloadManager.resolveOfflineAwareChannel(
                        context = context,
                        channel = playable,
                        downloads = downloads
                    )
                    handleChannelSelection(resolvedChannel)
                },
                onToggleWatchlist = { neliViewModel.toggleWatchlist(it) },
                onDownloadMedia = { neliViewModel.addDownload(it) },
                onDownloadEpisode = { ep ->
                    neliViewModel.addEpisodeDownload(
                        episode = ep,
                        seriesTitle = selectedMedia.title,
                        seriesPoster = selectedMedia.posterUrl
                    )
                },
                onDownloadMediaWithQuality = { media, quality ->
                    neliViewModel.addDownload(media, quality)
                },
                onDownloadEpisodeWithQuality = { ep, quality ->
                    neliViewModel.addEpisodeDownload(
                        episode = ep,
                        seriesTitle = selectedMedia.title,
                        seriesPoster = selectedMedia.posterUrl,
                        quality = quality
                    )
                },
                onSelectRecommendedMedia = { rec ->
                    neliViewModel.openMediaDetails(rec.id)
                },
                onOpenDownloadsTab = {
                    neliViewModel.selectTab(BottomNavTab.DOWNLOAD)
                },
                onDismissDownloadBanner = {
                    neliViewModel.dismissDownloadBanner()
                },
                modifier = Modifier.fillMaxSize()
            )
        }
        return
    }

    val mainTabsContent: @Composable () -> Unit = {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight()
        ) {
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
                        isSearchOpen = false
                        neliViewModel.openMediaDetails(media.id)
                    },
                    onChannelSelected = { ch ->
                        handleChannelSelection(ch)
                    }
                )
            } else {
                when (selectedTab) {
                    BottomNavTab.DISCOVERY -> {
                        DiscoveryTabContent(
                            selectedFilter = selectedDiscoveryFilter,
                            onFilterSelected = { selectedDiscoveryFilter = it },
                            mediaCatalog = mediaCatalog,
                            episodesCatalog = episodesCatalog,
                            onMediaSelected = { media ->
                                neliViewModel.openMediaDetails(media.id)
                            },
                            onPlayMedia = { media ->
                                val playable = OfflineDownloadManager.resolveOfflineAwareChannel(
                                    context = context,
                                    channel = media.toPlayableChannel(),
                                    downloads = downloads
                                )
                                handleChannelSelection(playable)
                            },
                            catalogRotationSeed = catalogRotationSeed,
                            isRefreshing = isRefreshingDiscovery,
                            onRefreshDiscovery = { neliViewModel.refreshDiscoveryCatalog(forceNetworkSync = true) },
                            onRotateMovies = { neliViewModel.rotateDiscoveryMovies() }
                        )
                    }

                    BottomNavTab.SEARCH -> {
                        if (isTvDevice) {
                            com.example.ui.tv.NeliTvVoiceSearchScreen(
                                channels = liveChannels,
                                mediaCatalog = mediaCatalog,
                                initialQuery = searchQuery,
                                autoTriggerVoiceTick = tvVoiceSearchTriggerTick,
                                onQueryChanged = { searchQuery = it },
                                onChannelSelected = { ch -> handleChannelSelection(ch) },
                                onMediaSelected = { media ->
                                    neliViewModel.openMediaDetails(media.id)
                                },
                                onPlayMediaDirectly = { media ->
                                    val playable = OfflineDownloadManager.resolveOfflineAwareChannel(
                                        context = context,
                                        channel = media.toPlayableChannel(),
                                        downloads = downloads
                                    )
                                    handleChannelSelection(playable)
                                }
                            )
                        } else {
                            SearchScreen(
                                channels = liveChannels,
                                mediaCatalog = mediaCatalog,
                                onChannelSelected = { ch -> handleChannelSelection(ch) },
                                onMediaSelected = { media ->
                                    neliViewModel.openMediaDetails(media.id)
                                }
                            )
                        }
                    }

                    BottomNavTab.DOWNLOAD -> {
                        DownloadTabContent(
                            downloads = downloads,
                            downloadProgress = downloadProgress,
                            downloadedIds = downloadedIds,
                            downloadingIds = downloadingIds,
                            mediaCatalog = mediaCatalog,
                            isOfflineMode = isOfflineMode,
                            downloadBannerMessage = downloadBannerMessage,
                            onDismissBanner = { neliViewModel.dismissDownloadBanner() },
                            onStartQuickDownload = { media -> pendingQuickDownloadMedia = media },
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
                                val playable = OfflineDownloadManager.resolveOfflineAwareChannel(
                                    context = context,
                                    channel = media.toPlayableChannel(),
                                    downloads = downloads
                                )
                                onChannelSelected(playable)
                            },
                            onDeleteDownload = { id -> neliViewModel.deleteDownload(id) }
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
                                    val act = com.example.data.AuthenticationRepository.findActivity(context)
                                    if (act != null && !isOfflineMode && !isTvDevice) {
                                        NeliAdManager.showDownloadRewardedAd(act) {
                                            neliViewModel.addDownload(quickMedia, chosenQuality)
                                        }
                                    } else {
                                        neliViewModel.addDownload(quickMedia, chosenQuality)
                                    }
                                },
                                onDismiss = { pendingQuickDownloadMedia = null }
                            )
                        }
                    }

                    BottomNavTab.ACCOUNT -> {
                        val hostActivity = remember(context) {
                            com.example.data.AuthenticationRepository.findActivity(context)
                        }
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
                            onCompleteGoogleSignIn = { googleEmail, googleName ->
                                neliViewModel.completeGoogleSignIn(
                                    email = googleEmail,
                                    displayName = googleName,
                                    uiContext = hostActivity ?: context
                                )
                            },
                            onDismissGoogleSignInSheet = {
                                neliViewModel.dismissGoogleSignInSheet()
                            },
                            onSignUp = { realName, email, password ->
                                neliViewModel.signUpUser(realName, email, password)
                            },
                            onSignIn = { email, password ->
                                neliViewModel.signInUser(email, password)
                            },
                            onSignInAsGuest = { guestName ->
                                neliViewModel.signInAsGuest(guestName)
                            },
                            onSignInWithPhone = { phone, name, password ->
                                neliViewModel.signInWithPhone(phone, name, password)
                            },
                            onSignInWithPhoneCredentials = { phoneOrUsername, password ->
                                neliViewModel.signInWithPhoneCredentials(phoneOrUsername, password)
                            },
                            onSignUpWithPhone = { username, phone, password ->
                                neliViewModel.signUpWithPhone(username, phone, password)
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
                                        neliViewModel.openMediaDetails(existingMedia.id)
                                    }
                                }
                            },
                            onResumeContinueWatching = { entry ->
                                val matchedMedia = MediaContentRepository.getMediaById(entry.id)
                                    ?: entry.seriesId.takeIf { it.isNotBlank() }?.let { MediaContentRepository.getMediaById(it) }
                                if (matchedMedia != null && matchedMedia.streamUrl.isNotBlank() && !entry.isSeries) {
                                    handleChannelSelection(matchedMedia.toPlayableChannel())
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
                                            isLiveBroadcast = false,
                                            seriesId = entry.seriesId,
                                            episodeId = if (entry.isSeries) entry.id else ""
                                        )
                                    )
                                } else if (matchedMedia != null) {
                                    neliViewModel.openMediaDetails(matchedMedia.id)
                                }
                            },
                            usernameUpdateMessage = usernameUpdateMessage,
                            onUpdateUsername = { newUsername ->
                                neliViewModel.updateUsername(newUsername)
                            },
                            onClearUsernameUpdateMessage = {
                                neliViewModel.clearUsernameUpdateMessage()
                            },
                            onOpenNeliAi = onOpenNeliAi
                        )
                    }

                    BottomNavTab.HOME -> {
                        LiveTvHomeTab(
                            liveChannels = liveChannels,
                            mediaCatalog = mediaCatalog,
                            selectedCategory = selectedLiveCategory,
                            listState = neliViewModel.homeLiveTvListState,
                            isOfflineMode = isOfflineMode,
                            isRefreshing = isRefreshingLiveTv,
                            isTvDevice = isTvDevice,
                            isPremiumActive = isPremiumActive,
                            lockedChannelIds = lockedChannelIds,
                            lockAllForFree = lockAllForFree,
                            isCastActive = isCastActive,
                            onCastClick = { showCastDialog = true },
                            onSearchClick = {
                                isSearchOpen = false
                                neliViewModel.selectTab(BottomNavTab.SEARCH)
                            },
                            onOpenDiscovery = {
                                isSearchOpen = false
                                neliViewModel.selectTab(BottomNavTab.DISCOVERY)
                            },
                            onMediaSelected = { media ->
                                neliViewModel.openMediaDetails(media.id)
                            },
                            onRefresh = { neliViewModel.refreshLiveTvFeed() },
                            onOpenDownloads = { neliViewModel.selectTab(BottomNavTab.DOWNLOAD) },
                            onCategorySelected = { neliViewModel.selectLiveCategory(it) },
                            onChannelSelected = { ch -> handleChannelSelection(ch) },
                            adminSmsMessage = adminSmsMessage,
                            adminBannerPlacement = adminBannerPlacement
                        )
                    }
                }
            }
        }
    }

    if (isTvDevice) {
        // Smart TV Layout: Side Navigation Rail (Home, Discovery, Plans, Downloads, Account) + TV TopBar + Content (NO cast button, NO bottom menu)
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(Color(0xFF060919))
                .testTag("home_screen_tv")
        ) {
            Row(modifier = Modifier.fillMaxSize()) {
            NeliTvSideNavigationRail(
                selectedTab = selectedTab,
                onTabSelected = { tab ->
                    isSearchOpen = false
                    neliViewModel.selectTab(tab)
                },
                onOpenNeliAi = onOpenNeliAi,
                activeDownloadCount = downloadingIds.size
            )

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
            ) {
                NeliTvTopBar(
                    activeTabLabel = when (selectedTab) {
                        BottomNavTab.HOME -> "Live TV & Sports"
                        BottomNavTab.DISCOVERY -> "Discovery (Movies & Series)"
                        BottomNavTab.SEARCH -> "TV Voice Search"
                        BottomNavTab.DOWNLOAD -> "Downloads"
                        BottomNavTab.ACCOUNT -> "Account & Settings"
                    },
                    searchQuery = searchQuery,
                    onSearchQueryChange = { searchQuery = it },
                    isSearchOpen = isSearchOpen,
                    onToggleSearch = {
                        if (selectedTab == BottomNavTab.SEARCH) {
                            isSearchOpen = false
                            searchQuery = ""
                            neliViewModel.selectTab(BottomNavTab.HOME)
                        } else {
                            isSearchOpen = false
                            neliViewModel.selectTab(BottomNavTab.SEARCH)
                        }
                    },
                    onVoiceSearchClick = {
                        isSearchOpen = false
                        neliViewModel.selectTab(BottomNavTab.SEARCH)
                        tvVoiceSearchTriggerTick += 1
                    },
                    onOpenNeliAi = onOpenNeliAi,
                    adminSmsMessage = adminSmsMessage
                )

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                ) {
                    mainTabsContent()
                }
            }
            }
        }
    } else {
        // Mobile & Tablet Layout: Pure OLED Black Canvas (zero heavy animated canvas background for 60/120fps scroll)
        val showStandaloneTopBar = selectedTab != BottomNavTab.HOME || isSearchOpen
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(if (NeliThemeManager.isLightMode) Color(0xFFFFF7F6) else Color(0xFF000000))
                .testTag("home_screen")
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
                            neliViewModel.selectTab(BottomNavTab.DOWNLOAD)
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

                // Pure-black Netflix-style docked mobile bottom navigation bar
                NeliBottomBar(
                    selectedTab = selectedTab,
                    onTabSelected = { tab ->
                        isSearchOpen = false
                        neliViewModel.selectTab(tab)
                    },
                    activeDownloadCount = downloadingIds.size
                )
            }

            // Launch welcome / v2.5 update dialog with notification prompt
            NeliV25WelcomeUpdateDialog()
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

    val allPrioritizedChannels = remember(liveChannels) {
        ChannelRepository.getPrioritizedAllChannels(liveChannels)
    }

    val azamChannels = remember(allPrioritizedChannels) {
        allPrioritizedChannels.filter { it.isAzamPriority }
    }

    // Prioritize Sinema Zetu, Azam One, Azam Sports 1 HD, Azam Two, Azam Sports 2 HD, Wasafi TV in hero carousel
    val featuredHeroChannels = remember(allPrioritizedChannels, azamChannels) {
        val base = (azamChannels + ChannelRepository.homePageFeaturedChannels)
            .distinctBy { it.id }
            .ifEmpty { allPrioritizedChannels }
        val sinemaFirst = base.firstOrNull { it.name.contains("sinema", ignoreCase = true) }
        val ordered = if (sinemaFirst != null) {
            listOf(sinemaFirst) + base.filterNot { it.id == sinemaFirst.id }
        } else {
            base
        }
        ordered.take(8)
    }

    // Family-safe Movies & Series rail for the Homepage (never includes adult items)
    val homeMoviesAndSeries = remember(mediaCatalog) {
        mediaCatalog
            .filter { !it.isAdult && (it.posterUrl.isNotBlank() || it.backdropUrl.isNotBlank()) }
            .take(18)
    }

    val heroBackdropUrls = remember(homeMoviesAndSeries) {
        homeMoviesAndSeries
            .mapNotNull { it.backdropUrl.ifBlank { it.posterUrl }.takeIf { url -> url.startsWith("http") } }
            .distinct()
            .take(8)
    }

    val liveCategories = remember {
        listOf("All Channels", "Sports", "Movies", "Kids", "Music", "News", "Other")
    }

    val isAllSelected = selectedCategory.equals("All", true) || selectedCategory.equals("All Channels", true)

    val filteredChannels = remember(selectedCategory, allPrioritizedChannels) {
        when {
            selectedCategory.equals("All", true) || selectedCategory.equals("All Channels", true) -> {
                allPrioritizedChannels
            }
            selectedCategory.equals("Sports", true) -> {
                allPrioritizedChannels.filter { ch ->
                    ch.categories.any {
                        it.equals("sports", true) || it.equals("sport", true) ||
                            it.equals("football", true) || it.equals("europe", true)
                    } || ch.name.contains("sport", ignoreCase = true) ||
                        ch.name.contains("epl", ignoreCase = true) ||
                        ch.name.contains("espn", ignoreCase = true) ||
                        ch.name.contains("bein", ignoreCase = true) ||
                        ch.name.contains("sk moments", ignoreCase = true)
                }
            }
            selectedCategory.equals("Kids", true) -> {
                allPrioritizedChannels.filter { ch ->
                    ch.categories.any {
                        it.equals("kids", true) || it.equals("kid", true) ||
                            it.contains("cartoon", true) || it.contains("animation", true)
                    } || ch.name.contains("tom and jerry", ignoreCase = true) ||
                        ch.name.contains("pop kids", ignoreCase = true) ||
                        ch.name.contains("baby", ignoreCase = true)
                }
            }
            selectedCategory.equals("Movies", true) -> {
                allPrioritizedChannels.filter { ch ->
                    ch.categories.any {
                        it.equals("movies", true) || it.equals("movie", true) || it.contains("cinema", true)
                    } || ch.name.contains("movie", ignoreCase = true) ||
                        ch.name.contains("cinema", ignoreCase = true) ||
                        ch.name.contains("sinema", ignoreCase = true) ||
                        ch.name.contains("mbc 2", ignoreCase = true)
                }
            }
            selectedCategory.equals("Music", true) -> {
                allPrioritizedChannels.filter { ch ->
                    ch.categories.any { it.equals("music", true) } ||
                        ch.name.contains("trace", ignoreCase = true) ||
                        ch.name.contains("wasafi", ignoreCase = true) ||
                        ch.name.contains("crown", ignoreCase = true)
                }
            }
            selectedCategory.equals("News", true) -> {
                allPrioritizedChannels.filter { ch ->
                    ch.categories.any { it.equals("news", true) } ||
                        ch.name.contains("news", ignoreCase = true) ||
                        ch.name.contains("bbc", ignoreCase = true) ||
                        ch.name.contains("cnn", ignoreCase = true) ||
                        ch.name.contains("jazeera", ignoreCase = true) ||
                        ch.name.contains("utv", ignoreCase = true)
                }
            }
            selectedCategory.equals("Other", true) -> {
                allPrioritizedChannels.filter { ch ->
                    ch.categories.any { it.equals("other", true) || it.equals("entertainment", true) } ||
                        ch.categories.isEmpty()
                }
            }
            else -> {
                allPrioritizedChannels.filter { ch ->
                    ch.categories.any { it.equals(selectedCategory, true) }
                }
            }
        }
    }

    // Lift lock evaluation ONCE for the entire channel list (zero StateFlow churn per tile during fast scroll)
    val lockedChannelIdLookup = remember(
        filteredChannels,
        lockAllForFree,
        lockAllAzamForFree,
        lockedChannelIds,
        isPremiumActive,
        isTvDevice
    ) {
        if (isTvDevice) {
            emptySet()
        } else {
            filteredChannels.mapNotNull { ch ->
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
    val columnsPerRow = screenProfile.liveChannelGridColumns

    // On "All Channels" mode, show the top 2 rows (4 tiles) directly under Hero,
    // followed by Movies & Series poster rail, then the rest of the live channels smoothly!
    val topFeaturedRows = remember(filteredChannels, columnsPerRow, isAllSelected) {
        val count = if (isAllSelected) columnsPerRow * 2 else filteredChannels.size
        filteredChannels.take(count).chunked(columnsPerRow)
    }
    val remainingChannelRows = remember(filteredChannels, columnsPerRow, isAllSelected) {
        if (isAllSelected) {
            filteredChannels.drop(columnsPerRow * 2).chunked(columnsPerRow)
        } else {
            emptyList()
        }
    }

    val cutoutTop = WindowInsets.displayCutout.asPaddingValues().calculateTopPadding()
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val safeTopInset = if (isTvDevice) 8.dp else maxOf(cutoutTop, statusTop) + 6.dp

    PullToRefreshBox(
        isRefreshing = isRefreshing,
        onRefresh = onRefresh,
        state = pullToRefreshState,
        indicator = {
            PullToRefreshDefaults.Indicator(
                state = pullToRefreshState,
                isRefreshing = isRefreshing,
                containerColor = Color(0xFF141414),
                color = NeliMagenta,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = safeTopInset)
            )
        },
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF000000))
            .testTag("live_tv_pull_to_refresh_box")
    ) {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .testTag("channels_grid"),
            contentPadding = PaddingValues(bottom = 28.dp)
        ) {
            // 1. Full-Bleed Netflix-Style Cinematic Hero Carousel (with floating NeliTv brand mark)
            if (featuredHeroChannels.isNotEmpty()) {
                if (adminSmsMessage.isNotBlank() && adminBannerPlacement == AdminBannerPlacement.ABOVE_SLIDER) {
                    item(key = "admin_sms_above_slider", contentType = "admin_banner") {
                        AdminTopSmsNotificationBanner(
                            smsMessage = adminSmsMessage,
                            modifier = Modifier
                                .padding(top = safeTopInset, start = 16.dp, end = 16.dp, bottom = 6.dp)
                                .clip(RoundedCornerShape(10.dp))
                        )
                    }
                }

                item(key = "netflix_hero_carousel", contentType = "hero") {
                    LiveTvHeroBanner(
                        heroChannels = featuredHeroChannels,
                        backdropUrls = heroBackdropUrls,
                        topInset = if (adminSmsMessage.isNotBlank() && adminBannerPlacement == AdminBannerPlacement.ABOVE_SLIDER) 8.dp else safeTopInset,
                        showFloatingTopChrome = !isTvDevice,
                        isCastActive = isCastActive,
                        onCastClick = onCastClick,
                        onSearchClick = onSearchClick,
                        onPlayChannel = onChannelSelected
                    )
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
                            .padding(horizontal = 16.dp, vertical = 8.dp)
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

            // 2. "All Channels" Section Header (Vertical crimson bar + Bold title + "See All >")
            item(key = "all_channels_section_header", contentType = "section_header") {
                NetflixSectionHeader(
                    title = if (isAllSelected) "All Channels" else selectedCategory,
                    actionText = if (isAllSelected) "See All" else "Show All",
                    onActionClick = {
                        if (!isAllSelected) {
                            onCategorySelected("All")
                        } else if (remainingChannelRows.isNotEmpty()) {
                            coroutineScope.launch {
                                listState.animateScrollToItem(index = 6)
                            }
                        }
                    },
                    onRefreshClick = onRefresh,
                    isRefreshing = isRefreshing
                )
            }

            // 3. Empty state if no channels loaded
            if (topFeaturedRows.isEmpty()) {
                item(key = "empty_live_channels_retry_card", contentType = "empty_state") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 20.dp)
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
                            text = if (isRefreshing) {
                                "Inapakia chaneli za Live TV..."
                            } else {
                                "Hakuna chaneli zilizoonekana kwa sasa. Hakikisha una mtandao kisha bonyeza Jaribu Tena."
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
                                text = "Jaribu Tena",
                                color = Color.White,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            } else {
                // Featured 2-column cinema channel rows (each row is its own lightweight LazyColumn item!)
                itemsIndexed(
                    items = topFeaturedRows,
                    key = { rowIdx, row -> "top_ch_row_${rowIdx}_${row.firstOrNull()?.id.orEmpty()}" },
                    contentType = { _, _ -> "channel_row" }
                ) { rowIndex, rowItems ->
                    ChannelGridRowItem(
                        rowItems = rowItems,
                        columnsPerRow = columnsPerRow,
                        lockedChannelIds = lockedChannelIdLookup,
                        onChannelSelected = onChannelSelected,
                        modifier = if (rowIndex == 0) Modifier.testTag("all_channels_vertical_block_0") else Modifier
                    )
                }
            }

            // 4. "Movies & Series" Horizontal Cinema Poster Rail (matches reference image directly below 2x2 channels!)
            if (isAllSelected && homeMoviesAndSeries.isNotEmpty()) {
                item(key = "movies_series_section_header", contentType = "section_header") {
                    Spacer(modifier = Modifier.height(14.dp))
                    NetflixSectionHeader(
                        title = "Movies & Series",
                        actionText = "See All",
                        onActionClick = onOpenDiscovery
                    )
                }

                item(key = "movies_series_poster_rail", contentType = "poster_rail") {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("home_movies_series_rail")
                    ) {
                        items(
                            items = homeMoviesAndSeries,
                            key = { media -> "home_vod_${media.id}" },
                            contentType = { "vod_poster" }
                        ) { media ->
                            NetflixMoviePosterCard(
                                media = media,
                                onClick = { onMediaSelected(media) }
                            )
                        }
                    }
                }
            }

            // 5. Sleek Category Filter Pills + Remaining Live Channels Grid
            item(key = "live_tv_category_chips_item", contentType = "category_chips") {
                Spacer(modifier = Modifier.height(14.dp))
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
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
                        Box(
                            modifier = Modifier
                                .tvGeminiFocusable(
                                    shape = RoundedCornerShape(20.dp),
                                    focusScale = 1.1f,
                                    borderWidth = 2.dp,
                                    onClick = { onCategorySelected(if (category == "All Channels") "All" else category) }
                                )
                                .clip(RoundedCornerShape(20.dp))
                                .then(
                                    if (isSelected) {
                                        Modifier.background(NeliLogoButtonBrush)
                                    } else {
                                        Modifier.background(Color(0xFF141414))
                                    }
                                )
                                .border(
                                    width = 1.dp,
                                    color = if (isSelected) Color(0x8800E5FF) else Color(0xFF282828),
                                    shape = RoundedCornerShape(20.dp)
                                )
                                .clickable { onCategorySelected(if (category == "All Channels") "All" else category) }
                                .padding(horizontal = 16.dp, vertical = 8.dp)
                                .testTag("live_cat_chip_$category")
                        ) {
                            Text(
                                text = category,
                                color = if (isSelected) Color.White else Color(0xFFD4D4D8),
                                fontSize = 12.5.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
            }

            // Remaining Live Channels (ultra-fast flat 2-column rows)
            if (remainingChannelRows.isNotEmpty()) {
                item(key = "more_live_channels_header", contentType = "section_header") {
                    NetflixSectionHeader(
                        title = "Live Sports & More TV",
                        actionText = "${filteredChannels.size} live",
                        showArrow = false,
                        onActionClick = {}
                    )
                }

                itemsIndexed(
                    items = remainingChannelRows,
                    key = { rowIdx, row -> "more_ch_row_${rowIdx}_${row.firstOrNull()?.id.orEmpty()}" },
                    contentType = { _, _ -> "channel_row" }
                ) { rowIndex, rowItems ->
                    ChannelGridRowItem(
                        rowItems = rowItems,
                        columnsPerRow = columnsPerRow,
                        lockedChannelIds = lockedChannelIdLookup,
                        onChannelSelected = onChannelSelected,
                        modifier = Modifier.testTag("all_channels_vertical_block_${rowIndex + 1}")
                    )
                }
            }

            // Subtle AdMob Banner anchored cleanly at the end of the feed (zero scroll stutter!)
            item(key = "home_admob_banner_below_live_tv", contentType = "ad_banner") {
                AdMobBannerAd(
                    adTag = "home_below_live_tv",
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp, bottom = 4.dp)
                )
            }
        }
    }
}

@Composable
private fun ChannelGridRowItem(
    rowItems: List<LiveChannel>,
    columnsPerRow: Int,
    lockedChannelIds: Set<String>,
    onChannelSelected: (LiveChannel) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp, vertical = 9.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        for (channel in rowItems) {
            Box(modifier = Modifier.weight(1f)) {
                ChannelCard(
                    channel = channel,
                    isLockedOverride = lockedChannelIds.contains(channel.id),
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
    isRefreshing: Boolean = false
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp, vertical = 12.dp),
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
                fontSize = 19.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = (-0.3).sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (onRefreshClick != null) {
                IconButton(
                    onClick = onRefreshClick,
                    modifier = Modifier
                        .size(32.dp)
                        .testTag("refresh_live_tv_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = "Refresh Live TV",
                        tint = if (isRefreshing) NeliNeonCyan else Color(0xFF9CA3AF),
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            if (actionText.isNotBlank()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .clickable(enabled = showArrow, onClick = onActionClick)
                        .padding(horizontal = 4.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = actionText,
                        color = Color(0xFFD4D4D8),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    if (showArrow) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = null,
                            tint = Color(0xFFD4D4D8),
                            modifier = Modifier.size(17.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun NetflixMoviePosterCard(
    media: MediaContent,
    onClick: () -> Unit
) {
    val context = LocalContext.current
    val imageUrl = remember(media.id, media.posterUrl, media.backdropUrl) {
        media.posterUrl.ifBlank { media.backdropUrl }
    }
    val posterRequest = remember(media.id, imageUrl) {
        ImageRequest.Builder(context)
            .data(imageUrl.ifBlank { null })
            .size(240, 360)
            .memoryCachePolicy(CachePolicy.ENABLED)
            .diskCachePolicy(CachePolicy.ENABLED)
            .crossfade(false)
            .build()
    }
    val shape = RoundedCornerShape(10.dp)

    Box(
        modifier = Modifier
            .width(114.dp)
            .aspectRatio(2f / 3f)
            .clip(shape)
            .background(Color(0xFF141414))
            .border(0.8.dp, Color(0xFF262626), shape)
            .clickable(onClick = onClick)
            .testTag("home_vod_poster_${media.id}")
    ) {
        AsyncImage(
            model = posterRequest,
            contentDescription = media.title,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )

        // Crisp bottom title scrim so every poster stays identifiable
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(46.dp)
                .background(
                    Brush.verticalGradient(
                        colors = listOf(Color.Transparent, Color(0xE6000000))
                    )
                )
        )

        Text(
            text = media.title,
            color = Color.White,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(horizontal = 7.dp, vertical = 6.dp)
        )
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
    val name = channel.name.lowercase()
    return when {
        name.contains("sinema") -> "Filamu za Kiswahili & Bongo Movies"
        name.contains("sport") || name.contains("epl") -> "Ligi Kuu Tanzania & Live Sports HD"
        name.contains("azam one") -> "Habari, Tamthilia & Burudani 24/7"
        name.contains("azam two") -> "Tamthilia Kali & Vipindi Maalum"
        name.contains("wasafi") || name.contains("crown") -> "Muziki, Burudani & Vipindi vya Vijana"
        name.contains("utv") || name.contains("zbc") -> "Habari za Kitaifa & Vipindi vya Moja kwa Moja"
        channel.description.isNotBlank() -> channel.description
        else -> "Watch ${channel.name} Live 24/7 in HD"
    }
}

@Composable
private fun LiveTvHeroBanner(
    heroChannels: List<LiveChannel>,
    backdropUrls: List<String>,
    topInset: androidx.compose.ui.unit.Dp,
    showFloatingTopChrome: Boolean,
    isCastActive: Boolean,
    onCastClick: () -> Unit,
    onSearchClick: () -> Unit,
    onPlayChannel: (LiveChannel) -> Unit
) {
    val pagerState = rememberPagerState(pageCount = { heroChannels.size })
    val coroutineScope = rememberCoroutineScope()
    val screenProfile = rememberNeliScreenProfile()

    LaunchedEffect(heroChannels.size) {
        if (heroChannels.size > 1) {
            while (true) {
                delay(6000)
                if (!pagerState.isScrollInProgress) {
                    val next = (pagerState.currentPage + 1) % heroChannels.size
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
            isTablet -> 440.dp
            isNarrow -> 350.dp
            else -> 392.dp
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
                    val channel = heroChannels[page]
                    val context = LocalContext.current
                    val palette = remember(channel.id, channel.name, channel.categories) {
                        com.example.ui.components.resolveChannelGlowPalette(channel)
                    }
                    val backdropUrl = remember(page, backdropUrls) {
                        backdropUrls.getOrNull(page % backdropUrls.size.coerceAtLeast(1)).orEmpty()
                    }
                    val primaryLogo = remember(channel.id, channel.thumbnailUrl) {
                        ChannelRepository.resolveGuaranteedChannelLogoUrl(channel)
                    }
                    val (titleLineOne, titleLineTwo) = remember(channel.name) {
                        splitHeroDisplayTitle(channel.name)
                    }
                    val subtitle = remember(channel.id, channel.name, channel.description) {
                        resolveHeroSubtitle(channel)
                    }

                    val backdropRequest = remember(backdropUrl) {
                        ImageRequest.Builder(context)
                            .data(backdropUrl.ifBlank { null })
                            .size(960, 640)
                            .memoryCachePolicy(CachePolicy.ENABLED)
                            .diskCachePolicy(CachePolicy.ENABLED)
                            .crossfade(false)
                            .build()
                    }

                    val logoRequest = remember(channel.id, primaryLogo) {
                        ImageRequest.Builder(context)
                            .data(primaryLogo.ifBlank { null })
                            .addHeader(
                                "User-Agent",
                                "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"
                            )
                            .size(340, 340)
                            .memoryCachePolicy(CachePolicy.ENABLED)
                            .diskCachePolicy(CachePolicy.ENABLED)
                            .crossfade(false)
                            .build()
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(
                                        palette.primaryGlow,
                                        palette.secondaryGlow,
                                        Color(0xFF000000)
                                    )
                                )
                            )
                            .clickable { onPlayChannel(channel) }
                    ) {
                        // Layer 1: Full-bleed cinema backdrop image when available
                        if (backdropUrl.isNotBlank()) {
                            AsyncImage(
                                model = backdropRequest,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .alpha(0.72f)
                            )
                        } else if (primaryLogo.isNotBlank()) {
                            // Subtle right-anchored channel watermark if catalog backdrop hasn't synced yet
                            AsyncImage(
                                model = logoRequest,
                                contentDescription = null,
                                contentScale = ContentScale.Fit,
                                modifier = Modifier
                                    .align(Alignment.CenterEnd)
                                    .padding(end = 28.dp, top = 24.dp)
                                    .size(if (isTablet) 210.dp else 156.dp)
                                    .alpha(0.88f)
                            )
                        }

                        // Layer 2: Top status-bar scrim + Left reading scrim + Bottom seamless fade into #000000
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.verticalGradient(
                                        0.0f to Color(0xBB000000),
                                        0.24f to Color(0x22000000),
                                        0.62f to Color(0x66000000),
                                        0.86f to Color(0xDD000000),
                                        1.0f to Color(0xFF000000)
                                    )
                                )
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.horizontalGradient(
                                        0.0f to Color(0xE0000000),
                                        0.52f to Color(0x88000000),
                                        1.0f to Color(0x18000000)
                                    )
                                )
                        )

                        // Layer 3: Editorial Left-Aligned Headline, Subtitle & Red CTA Button
                        Column(
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .fillMaxWidth(if (isTablet) 0.62f else 0.86f)
                                .padding(start = 24.dp, end = 24.dp, bottom = 24.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            // Crimson LIVE pill
                            LiveIndicatorBadge()

                            // Dramatic two-tone stacked display title (White + NeliTv Logo Gradient)
                            Column(verticalArrangement = Arrangement.spacedBy((-6).dp)) {
                                Text(
                                    text = titleLineOne,
                                    color = Color.White,
                                    fontSize = if (isTablet) 42.sp else if (isNarrow) 32.sp else 36.sp,
                                    lineHeight = if (isTablet) 44.sp else if (isNarrow) 34.sp else 38.sp,
                                    fontWeight = FontWeight.Black,
                                    letterSpacing = (-1.2).sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = titleLineTwo,
                                    style = TextStyle(
                                        brush = NeliLogoGradientBrush,
                                        fontSize = if (isTablet) 42.sp else if (isNarrow) 32.sp else 36.sp,
                                        lineHeight = if (isTablet) 44.sp else if (isNarrow) 34.sp else 38.sp,
                                        fontWeight = FontWeight.Black,
                                        letterSpacing = (-1.0).sp
                                    ),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            // Crisp 1-line subtitle
                            Text(
                                text = subtitle,
                                color = Color(0xFFE4E4E7),
                                fontSize = if (isNarrow) 12.5.sp else 13.5.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )

                            Spacer(modifier = Modifier.height(4.dp))

                            // Pill-shaped NeliTv Logo Gradient CTA Button
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(28.dp))
                                    .background(NeliLogoButtonBrush)
                                    .clickable { onPlayChannel(channel) }
                                    .padding(horizontal = 22.dp, vertical = 11.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.PlayArrow,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(20.dp)
                                )
                                Text(
                                    text = "Watch Live Now",
                                    color = Color.White,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }
                }

                // Floating Top Chrome: NeliTv "N" logo top-left + clean Search button top-right (Cast removed)
                if (showFloatingTopChrome) {
                    Row(
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .fillMaxWidth()
                            .padding(top = topInset, start = 16.dp, end = 14.dp)
                            .testTag("top_nav_bar"),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.neli_logo),
                            contentDescription = "NeliTV Logo",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .testTag("header_brand_logo")
                        )

                        IconButton(
                            onClick = onSearchClick,
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(Color(0x7A000000))
                        ) {
                            Icon(
                                imageVector = Icons.Default.Search,
                                contentDescription = "Search",
                                tint = Color.White,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }

                // Subtle translucent circular Left / Right Carousel Arrows
                if (heroChannels.size > 1) {
                    IconButton(
                        onClick = {
                            coroutineScope.launch {
                                val prev = if (pagerState.currentPage - 1 < 0) {
                                    heroChannels.size - 1
                                } else {
                                    pagerState.currentPage - 1
                                }
                                pagerState.animateScrollToPage(prev)
                            }
                        },
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .padding(start = 8.dp)
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(Color(0x8A000000))
                            .border(0.8.dp, Color(0x44FFFFFF), CircleShape)
                            .testTag("hero_slider_prev_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                            contentDescription = "Previous Slide",
                            tint = Color.White,
                            modifier = Modifier.size(20.dp)
                        )
                    }

                    IconButton(
                        onClick = {
                            coroutineScope.launch {
                                val next = (pagerState.currentPage + 1) % heroChannels.size
                                pagerState.animateScrollToPage(next)
                            }
                        },
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .padding(end = 8.dp)
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(Color(0x8A000000))
                            .border(0.8.dp, Color(0x44FFFFFF), CircleShape)
                            .testTag("hero_slider_next_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = "Next Slide",
                            tint = Color.White,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

            // Centered Pagination Dot Strip directly beneath the Hero
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF000000))
                    .padding(top = 6.dp, bottom = 10.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                val dotCount = minOf(heroChannels.size, 8)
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
