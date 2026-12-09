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
    val isTvDevice = remember(context) {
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
    var activeGenrePage by rememberSaveable { mutableStateOf<String?>(null) }
    var activeLibrarySection by rememberSaveable { mutableStateOf(LibrarySectionTab.DOWNLOADS) }

    LaunchedEffect(externalTvVoiceSearchTick) {
        if (externalTvVoiceSearchTick > 0 && isTvDevice) {
            isSearchOpen = false
            activeGenrePage = null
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
    // - From MediaDetailScreen -> return to Genre screen or previous tab
    // - From Genre Screen -> return to previous tab
    // - From open search or non-Home tab -> return to Homepage
    BackHandler(enabled = selectedMedia != null || activeGenrePage != null || isSearchOpen || selectedTab != BottomNavTab.HOME) {
        if (selectedMedia != null) {
            neliViewModel.navigateBackFromMediaDetails()
        } else if (activeGenrePage != null) {
            activeGenrePage = null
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
                onOpenGenre = { genre ->
                    neliViewModel.navigateBackFromMediaDetails()
                    activeGenrePage = genre
                },
                onOpenDownloadsTab = {
                    neliViewModel.navigateBackFromMediaDetails()
                    activeGenrePage = null
                    neliViewModel.selectTab(BottomNavTab.LIBRARY)
                },
                onDismissDownloadBanner = {
                    neliViewModel.dismissDownloadBanner()
                },
                modifier = Modifier.fillMaxSize()
            )
        }
        return
    }

    val genreToShow = activeGenrePage
    if (genreToShow != null) {
        NeliplayGenreScreen(
            genreTitle = genreToShow,
            mediaCatalog = mediaCatalog,
            isTvDevice = isTvDevice,
            onBack = { activeGenrePage = null },
            onMediaSelected = { media ->
                neliViewModel.openMediaDetails(media.id)
            },
            modifier = modifier.fillMaxSize()
        )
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
                        neliViewModel.openMediaDetails(matchedMedia.id)
                    } else if (entry.isLiveBroadcast) {
                        ChannelRepository.getChannelById(entry.id)?.let { handleChannelSelection(it) }
                    }
                }

                when (selectedTab) {
                    BottomNavTab.HOME -> {
                        NeliplayMovieHomeTab(
                            mediaCatalog = mediaCatalog,
                            watchlistIds = watchlistIds,
                            isRefreshing = isRefreshingDiscovery,
                            isTvDevice = isTvDevice,
                            adminSmsMessage = adminSmsMessage,
                            onRefresh = { neliViewModel.refreshDiscoveryCatalog(forceNetworkSync = true) },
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
                            onOpenLibrary = {
                                activeLibrarySection = LibrarySectionTab.WATCHED
                                isSearchOpen = false
                                neliViewModel.selectTab(BottomNavTab.LIBRARY)
                            },
                            onOpenGenre = { genre ->
                                isSearchOpen = false
                                activeGenrePage = genre
                            }
                        )
                    }

                    BottomNavTab.LIVE_TV -> {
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
                                neliViewModel.selectTab(BottomNavTab.DISCOVERY)
                            },
                            onOpenDiscovery = {
                                isSearchOpen = false
                                neliViewModel.selectTab(BottomNavTab.DISCOVERY)
                            },
                            onMediaSelected = { media ->
                                neliViewModel.openMediaDetails(media.id)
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

                    BottomNavTab.DISCOVERY -> {
                        NeliplayInstagramDiscoveryScreen(
                            mediaCatalog = mediaCatalog,
                            liveChannels = liveChannels,
                            catalogRotationSeed = catalogRotationSeed,
                            isRefreshing = isRefreshingDiscovery,
                            isTvDevice = isTvDevice,
                            onRefreshDiscovery = { neliViewModel.refreshDiscoveryCatalog(forceNetworkSync = true) },
                            onShuffleExplore = { neliViewModel.rotateDiscoveryMovies() },
                            onMediaSelected = { media ->
                                neliViewModel.openMediaDetails(media.id)
                            },
                            onChannelSelected = { ch -> handleChannelSelection(ch) },
                            onOpenGenre = { genre ->
                                activeGenrePage = genre
                            }
                        )
                    }

                    BottomNavTab.LIBRARY -> {
                        NeliplayLibraryScreen(
                            selectedSection = activeLibrarySection,
                            onSelectSection = { activeLibrarySection = it },
                            downloads = downloads,
                            downloadProgress = downloadProgress,
                            downloadedIds = downloadedIds,
                            downloadingIds = downloadingIds,
                            watchlist = watchlist,
                            mediaCatalog = mediaCatalog,
                            isOfflineMode = isOfflineMode,
                            isTvDevice = isTvDevice,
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
                                neliViewModel.openMediaDetails(media.id)
                            },
                            onExploreMovies = {
                                isSearchOpen = false
                                neliViewModel.selectTab(BottomNavTab.DISCOVERY)
                            }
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
                        NeliplayMovieAccountScreen(
                            currentUser = currentUser,
                            authError = authError,
                            isAuthLoading = isAuthLoading,
                            firebaseConfig = firebaseConfig,
                            watchlist = watchlist,
                            downloadsCount = downloads.count { it.downloadStatus == "COMPLETED" },
                            isPremiumActive = isPremiumActive,
                            isTvDevice = isTvDevice,
                            usernameUpdateMessage = usernameUpdateMessage,
                            onSignInWithGoogle = {
                                neliViewModel.signInWithGoogle(hostActivity ?: context)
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
                            onResumeContinueWatching = resumeContinueWatchingEntry,
                            onOpenLibrarySection = { section ->
                                activeLibrarySection = section
                                isSearchOpen = false
                                neliViewModel.selectTab(BottomNavTab.LIBRARY)
                            },
                            onUpdateUsername = { newUsername ->
                                neliViewModel.updateUsername(newUsername)
                            },
                            onClearUsernameUpdateMessage = {
                                neliViewModel.clearUsernameUpdateMessage()
                            }
                        )
                    }
                }
            }
        }
    }

    if (isTvDevice) {
        // Smart TV Layout: Pure OLED Black canvas + D-Pad Side Navigation Rail + Simple TV TopBar (No Voice Search)
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(Color(0xFF000000))
                .testTag("home_screen_tv")
        ) {
            Row(modifier = Modifier.fillMaxSize()) {
                NeliTvSideNavigationRail(
                    selectedTab = selectedTab,
                    onTabSelected = { tab ->
                        isSearchOpen = false
                        activeGenrePage = null
                        neliViewModel.selectTab(tab)
                    },
                    activeDownloadCount = downloadingIds.size
                )

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                ) {
                    NeliTvTopBar(
                        activeTabLabel = when (selectedTab) {
                            BottomNavTab.HOME -> "Neliplay Cinema"
                            BottomNavTab.LIVE_TV -> "Live TV"
                            BottomNavTab.DISCOVERY -> "Discovery & Search"
                            BottomNavTab.LIBRARY -> "My Library"
                            BottomNavTab.ACCOUNT -> "Account & Settings"
                        },
                        searchQuery = searchQuery,
                        onSearchQueryChange = { searchQuery = it },
                        isSearchOpen = isSearchOpen,
                        onToggleSearch = {
                            if (selectedTab == BottomNavTab.DISCOVERY) {
                                isSearchOpen = false
                                searchQuery = ""
                                neliViewModel.selectTab(BottomNavTab.HOME)
                            } else {
                                isSearchOpen = false
                                neliViewModel.selectTab(BottomNavTab.DISCOVERY)
                            }
                        },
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
        // Mobile & Tablet Layout: Pure OLED Black Canvas with permanently docked 5-tab Bottom Navigation
        // Each of the 5 tabs renders its own clean inset-aware header; show standalone TopNavBar only when search overlay is active
        val showStandaloneTopBar = isSearchOpen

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

                // Permanently docked YouTube-style bottom navigation bar (sits cleanly above Android nav bar)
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

    // 1-based channel numbers for Smart TV remote number surfing (1 = Azam One, 2 = Azam Two, ...)
    val tvChannelNumberById = remember(allPrioritizedChannels, isTvDevice) {
        if (!isTvDevice) emptyMap()
        else allPrioritizedChannels.withIndex().associate { (index, ch) -> ch.id to (index + 1) }
    }

    val tvRegionInfo by com.example.data.UserLocationManager.regionInfo.collectAsState()
    val tvMovieHeroSlides = remember(mediaCatalog, isTvDevice, tvRegionInfo.countryCode) {
        if (!isTvDevice) emptyList()
        else pickInternationalActionHeroMovies(
            catalog = mediaCatalog,
            rotationSeed = System.currentTimeMillis() / (1000L * 60L * 5L),
            limit = 8,
            userCountryCode = tvRegionInfo.countryCode
        )
    }

    // Mobile portrait channel posters (Smart TV showcases Movies Hero Slider instead of Live TV promos)
    val heroSlides = remember(allPrioritizedChannels, isTvDevice) {
        if (isTvDevice) {
            buildSmartTvHeroSlides(allPrioritizedChannels)
        } else {
            buildMobilePortraitHeroSlides(allPrioritizedChannels)
        }
    }

    val liveCategories = remember {
        listOf("All Channels", "Movies", "Kids", "Music", "News", "Other")
    }

    val isAllSelected = selectedCategory.equals("All", true) || selectedCategory.equals("All Channels", true)

    val filteredChannels = remember(selectedCategory, allPrioritizedChannels) {
        when {
            selectedCategory.equals("All", true) || selectedCategory.equals("All Channels", true) -> {
                allPrioritizedChannels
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

    // Homepage displays Live TV channels exclusively in spacious, larger rows (zero movies on Homepage)
    val allChannelRows = remember(filteredChannels, columnsPerRow) {
        filteredChannels.chunked(columnsPerRow)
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
            contentPadding = PaddingValues(bottom = if (isTvDevice) 32.dp else 24.dp)
        ) {
            // 1. Hero Banner Carousel: Smart TV showcases International Action/Western Movies; Mobile shows Live TV posters
            if ((isTvDevice && tvMovieHeroSlides.isNotEmpty()) || heroSlides.isNotEmpty()) {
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
                    if (isTvDevice && tvMovieHeroSlides.isNotEmpty()) {
                        SmartTvMovieHeroSlider(
                            movies = tvMovieHeroSlides,
                            onSelectMovie = onMediaSelected
                        )
                    } else {
                        LiveTvHeroBanner(
                            heroSlides = heroSlides,
                            topInset = if (adminSmsMessage.isNotBlank() && adminBannerPlacement == AdminBannerPlacement.ABOVE_SLIDER) 10.dp else safeTopInset,
                            showFloatingTopChrome = !isTvDevice,
                            isTvDevice = isTvDevice,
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

            // 2. Sleek Category Filter Pills right below Hero Banner for quick channel filtering
            item(key = "live_tv_category_chips_item", contentType = "category_chips") {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp),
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

            // 3. "All Channels" Section Header
            item(key = "all_channels_section_header", contentType = "section_header") {
                NetflixSectionHeader(
                    title = if (isAllSelected) "All Channels" else selectedCategory,
                    actionText = if (isAllSelected) "${filteredChannels.size} live" else "Show All",
                    showArrow = !isAllSelected,
                    onActionClick = {
                        if (!isAllSelected) {
                            onCategorySelected("All")
                        }
                    },
                    onRefreshClick = onRefresh,
                    isRefreshing = isRefreshing
                )
            }

            // 4. Empty state or Spacious Larger Channel Rows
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
                itemsIndexed(
                    items = allChannelRows,
                    key = { rowIdx, row -> "ch_row_${rowIdx}_${row.firstOrNull()?.id.orEmpty()}" },
                    contentType = { _, _ -> "channel_row" }
                ) { rowIndex, rowItems ->
                    ChannelGridRowItem(
                        rowItems = rowItems,
                        columnsPerRow = columnsPerRow,
                        lockedChannelIds = lockedChannelIdLookup,
                        channelNumberById = tvChannelNumberById,
                        onChannelSelected = onChannelSelected,
                        modifier = Modifier.testTag("all_channels_vertical_block_$rowIndex")
                    )
                }
            }

            // Subtle AdMob Banner anchored cleanly at the end of the feed (zero scroll stutter!)
            if (!isTvDevice) {
                item(key = "home_admob_banner_below_live_tv", contentType = "ad_banner") {
                    AdMobBannerAd(
                        adTag = "home_below_live_tv",
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 14.dp, bottom = 6.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun ChannelGridRowItem(
    rowItems: List<LiveChannel>,
    columnsPerRow: Int,
    lockedChannelIds: Set<String>,
    channelNumberById: Map<String, Int> = emptyMap(),
    onChannelSelected: (LiveChannel) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        for (channel in rowItems) {
            Box(modifier = Modifier.weight(1f)) {
                ChannelCard(
                    channel = channel,
                    isLockedOverride = lockedChannelIds.contains(channel.id),
                    channelNumber = channelNumberById[channel.id],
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
            .padding(horizontal = 18.dp, vertical = 10.dp),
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

private data class HomeHeroSlide(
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
                lowerName == "utv" || lowerName.startsWith("utv ") || lowerId.contains("utv")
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

private fun buildSmartTvHeroSlides(allChannels: List<LiveChannel>): List<HomeHeroSlide> {
    if (allChannels.isEmpty()) return emptyList()
    val azamOne = findMatchingLiveChannel(allChannels, listOf("azam one", "azamone"))
        ?: allChannels.firstOrNull()
    val azamTwo = findMatchingLiveChannel(allChannels, listOf("azam two", "azamtwo"))
        ?: allChannels.getOrNull(1)
        ?: azamOne

    val slides = mutableListOf<HomeHeroSlide>()
    if (azamOne != null) {
        slides += HomeHeroSlide(
            id = "tv_azam_one_jack_ryan",
            channel = azamOne,
            artworkUrl = "https://web1.azamtvltd.co.tz/files/Jack%20Ryan%20-%20AzamTV%20Website%20-%20Generic%20(Swahili).jpg",
            displayTitle = "Azam One • Jack Ryan",
            subtitle = "Tamthilia ya Kusisimua (Kiswahili) • Moja kwa Moja Azam One",
            isTvLandscape = true
        )
        slides += HomeHeroSlide(
            id = "tv_azam_one_aurora",
            channel = azamOne,
            artworkUrl = "https://web1.azamtvltd.co.tz/files/Aurora%20-%20AzamTV%20Website%20-%20Generic%20(Swahili).jpg",
            displayTitle = "Azam One • Aurora",
            subtitle = "Tamthilia Maarufu (Kiswahili) • Moja kwa Moja Azam One",
            isTvLandscape = true
        )
        slides += HomeHeroSlide(
            id = "tv_azam_one_old_man",
            channel = azamOne,
            artworkUrl = "https://web1.azamtvltd.co.tz/files/The%20Old%20Man%20-%20AzamTV%20Website%20-%20Generic%20(Swahili).jpg",
            displayTitle = "Azam One • The Old Man",
            subtitle = "Tamthilia Kali (Kiswahili) • Moja kwa Moja Azam One",
            isTvLandscape = true
        )
    }
    if (azamTwo != null) {
        slides += HomeHeroSlide(
            id = "tv_azam_two_layl",
            channel = azamTwo,
            artworkUrl = "https://web1.azamtvltd.co.tz/files/LAYL.jpg",
            displayTitle = "Azam Two • LAYL",
            subtitle = "Tamthilia Maalum • Moja kwa Moja Azam Two",
            isTvLandscape = true
        )
        slides += HomeHeroSlide(
            id = "tv_azam_two_sultan",
            channel = azamTwo,
            artworkUrl = "https://web1.azamtvltd.co.tz/files/sultan.jpg",
            displayTitle = "Azam Two • Sultan",
            subtitle = "Tamthilia ya Kihistoria • Moja kwa Moja Azam Two",
            isTvLandscape = true
        )
        slides += HomeHeroSlide(
            id = "tv_azam_two_special",
            channel = azamTwo,
            artworkUrl = "https://encrypted-tbn0.gstatic.com/images?q=tbn:ANd9GcQUzt9i1fELN79yLJ6wnja-5Kq05JalshkVzd9SI7M46njcL-RLMisGLsyr&s=10",
            displayTitle = "Azam Two • Burudani",
            subtitle = "Tamthilia & Vipindi Maalum • Moja kwa Moja Azam Two",
            isTvLandscape = true
        )
    }
    return slides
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
    onPlayChannel: (LiveChannel) -> Unit
) {
    val pagerState = rememberPagerState(pageCount = { heroSlides.size })
    val coroutineScope = rememberCoroutineScope()
    val screenProfile = rememberNeliScreenProfile()

    LaunchedEffect(heroSlides.size) {
        if (heroSlides.size > 1) {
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

                // Floating Top Brand Lockup lowered comfortably below Android status bar: [N Logo] NeliTv
                if (showFloatingTopChrome) {
                    Row(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(top = topInset, start = 18.dp, end = 16.dp)
                            .testTag("top_nav_bar"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.neli_logo),
                            contentDescription = "Neliplay Logo",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .testTag("header_brand_logo")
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
 * Smart TV Cinema Hero Slider:
 * Showcases international Western & Action Movies from the live Hongniu API on Android TV
 * (replaces Live TV channel promos on TV and excludes Swahili narrated films from the hero).
 */
@Composable
private fun SmartTvMovieHeroSlider(
    movies: List<MediaContent>,
    onSelectMovie: (MediaContent) -> Unit
) {
    if (movies.isEmpty()) return
    val pagerState = rememberPagerState(pageCount = { movies.size })
    val coroutineScope = rememberCoroutineScope()
    val context = LocalContext.current

    LaunchedEffect(movies.size) {
        if (movies.size > 1) {
            while (true) {
                delay(6500)
                if (!pagerState.isScrollInProgress) {
                    val next = (pagerState.currentPage + 1) % movies.size
                    pagerState.animateScrollToPage(next)
                }
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 10.dp)
            .testTag("smart_tv_movie_hero_slider")
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(360.dp)
                .clip(RoundedCornerShape(22.dp))
                .background(Color(0xFF0A0D16))
                .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(22.dp))
        ) {
            HorizontalPager(
                state = pagerState,
                beyondViewportPageCount = 1,
                modifier = Modifier.fillMaxSize()
            ) { page ->
                val movie = movies[page]
                val artworkUrl = remember(movie.id, movie.backdropUrl, movie.posterUrl) {
                    MediaContentRepository.resolveGuaranteedMediaImageUrl(
                        movie.backdropUrl.ifBlank { movie.posterUrl },
                        movie.posterUrl,
                        movie.streamUrl
                    )
                }
                Box(modifier = Modifier.fillMaxSize()) {
                    coil.compose.AsyncImage(
                        model = coil.request.ImageRequest.Builder(context)
                            .data(artworkUrl)
                            .crossfade(true)
                            .build(),
                        contentDescription = movie.title,
                        contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                    // Cinematic left & bottom scrims for 10-foot TV legibility
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.horizontalGradient(
                                    colors = listOf(
                                        Color(0xEB05070E),
                                        Color(0xB805070E),
                                        Color(0x3305070E)
                                    )
                                )
                            )
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(
                                        Color.Transparent,
                                        Color(0x8805070E),
                                        Color(0xF005070E)
                                    )
                                )
                            )
                    )

                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .fillMaxWidth(0.68f)
                            .padding(start = 32.dp, bottom = 28.dp, end = 24.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(NeliMagenta)
                                    .padding(horizontal = 10.dp, vertical = 4.dp)
                            ) {
                                Text(
                                    text = "FEATURED MOVIE",
                                    color = Color.White,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Black,
                                    letterSpacing = 0.8.sp
                                )
                            }
                            Text(
                                text = listOfNotNull(
                                    movie.genre.takeIf { it.isNotBlank() },
                                    movie.releaseYear.takeIf { it.isNotBlank() },
                                    movie.duration.takeIf { it.isNotBlank() } ?: "HD"
                                ).joinToString(" • "),
                                color = Color(0xFFE2E8F0),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        Text(
                            text = movie.title,
                            color = Color.White,
                            fontSize = 30.sp,
                            fontWeight = FontWeight.Black,
                            maxLines = 1,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                        )

                        Text(
                            text = movie.synopsis.ifBlank {
                                "Stream ${movie.title} in crisp cinema quality on Neliplay Smart TV."
                            },
                            color = Color(0xFFD1D5DB),
                            fontSize = 14.sp,
                            lineHeight = 20.sp,
                            maxLines = 2,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                        )

                        Spacer(modifier = Modifier.height(4.dp))

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(24.dp))
                                    .background(NeliMagenta)
                                    .tvGeminiFocusable(
                                        shape = RoundedCornerShape(24.dp),
                                        focusScale = 1.07f,
                                        onClick = { onSelectMovie(movie) }
                                    )
                                    .clickable { onSelectMovie(movie) }
                                    .padding(horizontal = 22.dp, vertical = 12.dp)
                                    .testTag("tv_movie_hero_watch_btn_$page"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.PlayArrow,
                                    contentDescription = "Open Movie Details",
                                    tint = Color.White,
                                    modifier = Modifier.size(20.dp)
                                )
                                Text(
                                    text = "Watch Now",
                                    color = Color.White,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.ExtraBold
                                )
                            }
                        }
                    }
                }
            }

            // D-Pad Prev / Next Arrows
            if (movies.size > 1) {
                Row(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(18.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(Color(0x99000000))
                            .border(1.dp, Color.White.copy(alpha = 0.28f), CircleShape)
                            .tvGeminiFocusable(
                                shape = CircleShape,
                                focusScale = 1.12f,
                                onClick = {
                                    coroutineScope.launch {
                                        val prev = (pagerState.currentPage - 1 + movies.size) % movies.size
                                        pagerState.animateScrollToPage(prev)
                                    }
                                }
                            )
                            .clickable {
                                coroutineScope.launch {
                                    val prev = (pagerState.currentPage - 1 + movies.size) % movies.size
                                    pagerState.animateScrollToPage(prev)
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                            contentDescription = "Previous Movie",
                            tint = Color.White
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(Color(0x99000000))
                            .border(1.dp, Color.White.copy(alpha = 0.28f), CircleShape)
                            .tvGeminiFocusable(
                                shape = CircleShape,
                                focusScale = 1.12f,
                                onClick = {
                                    coroutineScope.launch {
                                        val next = (pagerState.currentPage + 1) % movies.size
                                        pagerState.animateScrollToPage(next)
                                    }
                                }
                            )
                            .clickable {
                                coroutineScope.launch {
                                    val next = (pagerState.currentPage + 1) % movies.size
                                    pagerState.animateScrollToPage(next)
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = "Next Movie",
                            tint = Color.White
                        )
                    }
                }
            }
        }

        // Slide indicator strip
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 10.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            for (i in movies.indices) {
                val isSelected = pagerState.currentPage == i
                Box(
                    modifier = Modifier
                        .padding(horizontal = 4.dp)
                        .height(6.dp)
                        .width(if (isSelected) 22.dp else 7.dp)
                        .clip(CircleShape)
                        .then(
                            if (isSelected) Modifier.background(NeliLogoGradientBrush)
                            else Modifier.background(Color(0xFF475569))
                        )
                )
            }
        }
    }
}

