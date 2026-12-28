package com.example.ui

import android.app.Application
import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AuthRepository
import com.example.data.AuthSessionState
import com.example.data.AuthenticationRepository
import com.example.data.ChannelRepository
import com.example.data.GoogleAutoSignInResult
import com.example.data.MediaContentRepository
import com.example.data.NeliAppUpdateManager
import com.example.data.NeliSubscriptionManager
import com.example.data.NeliSupabaseSyncManager
import com.example.data.OfflineDownloadManager
import com.example.data.TmdbRepository
import com.example.data.UserManager
import com.example.data.local.DownloadedItemEntity
import com.example.data.local.FirebaseConfigEntity
import com.example.data.local.NeliDatabase
import com.example.data.local.UserAccountEntity
import com.example.data.local.WatchlistItemEntity
import com.example.model.DownloadQualityOption
import com.example.model.EpisodeItem
import com.example.model.LiveChannel
import com.example.model.MediaContent
import com.example.ui.components.BottomNavTab
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

class NeliViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val dao = NeliDatabase.getInstance(application).mediaDao()
    val authenticationRepository = AuthenticationRepository(appContext, dao)
    val userManager = UserManager(appContext, dao, authenticationRepository)

    val mediaCatalog: StateFlow<List<MediaContent>> = MediaContentRepository.mediaCatalog
    val episodesCatalog: StateFlow<List<EpisodeItem>> = MediaContentRepository.episodesCatalog
    val catalogRotationSeed: StateFlow<Long> = MediaContentRepository.catalogRotationSeed
    val userInterests: StateFlow<Set<String>> = MediaContentRepository.userInterests
    val liveChannels: StateFlow<List<LiveChannel>> = ChannelRepository.liveChannelsFlow
    val firebaseSyncStatus: StateFlow<String> = MediaContentRepository.firebaseSyncStatus
    val downloadProgress: StateFlow<Map<String, Int>> = OfflineDownloadManager.downloadProgress
    val activeDownloadTitles: StateFlow<Map<String, String>> = OfflineDownloadManager.activeDownloadTitles
    val downloadBannerMessage: StateFlow<String?> = OfflineDownloadManager.downloadBannerMessage

    private val _isOfflineMode = MutableStateFlow(false)
    val isOfflineMode: StateFlow<Boolean> = _isOfflineMode.asStateFlow()

    private val _refreshFeedbackMessage = MutableStateFlow<String?>(null)
    val refreshFeedbackMessage: StateFlow<String?> = _refreshFeedbackMessage.asStateFlow()

    fun clearRefreshFeedback() {
        _refreshFeedbackMessage.value = null
    }

    private val _networkRestoredTick = MutableStateFlow(0L)
    val networkRestoredTick: StateFlow<Long> = _networkRestoredTick.asStateFlow()

    @Volatile
    private var autoRedirectedToDownloadsForOffline = false

    // Navigation state: always start on Homepage (Azam TV Live Streaming)
    private val _selectedTab = MutableStateFlow(BottomNavTab.HOME)
    val selectedTab: StateFlow<BottomNavTab> = _selectedTab.asStateFlow()

    // Preserved scroll positions across all primary tabs so returning from Details or Player lands
    // back at the exact row/item and search state the user was viewing.
    val homeMoviesListState: androidx.compose.foundation.lazy.LazyListState =
        androidx.compose.foundation.lazy.LazyListState()
    val homeLiveTvListState: androidx.compose.foundation.lazy.LazyListState =
        androidx.compose.foundation.lazy.LazyListState()
    val discoveryExploreListState: androidx.compose.foundation.lazy.LazyListState =
        androidx.compose.foundation.lazy.LazyListState()
    val discoverySearchListState: androidx.compose.foundation.lazy.LazyListState =
        androidx.compose.foundation.lazy.LazyListState()
    val libraryDownloadsListState: androidx.compose.foundation.lazy.LazyListState =
        androidx.compose.foundation.lazy.LazyListState()

    private val _discoverySearchQuery = MutableStateFlow("")
    val discoverySearchQuery: StateFlow<String> = _discoverySearchQuery.asStateFlow()

    fun updateDiscoverySearchQuery(query: String) {
        _discoverySearchQuery.value = query
    }

    private val _selectedLiveCategory = MutableStateFlow("All")
    val selectedLiveCategory: StateFlow<String> = _selectedLiveCategory.asStateFlow()

    fun selectLiveCategory(category: String) {
        _selectedLiveCategory.value = category
    }

    private val _selectedMediaId = MutableStateFlow<String?>(null)
    val selectedMediaId: StateFlow<String?> = _selectedMediaId.asStateFlow()

    private val _openedDownloadSeriesFolderKey = MutableStateFlow<String?>(null)
    val openedDownloadSeriesFolderKey: StateFlow<String?> = _openedDownloadSeriesFolderKey.asStateFlow()

    fun setOpenedDownloadSeriesFolderKey(folderKey: String?) {
        _openedDownloadSeriesFolderKey.value = folderKey
    }

    private val _isRefreshingLiveTv = MutableStateFlow(false)
    val isRefreshingLiveTv: StateFlow<Boolean> = _isRefreshingLiveTv.asStateFlow()

    private val _isRefreshingDiscovery = MutableStateFlow(false)
    val isRefreshingDiscovery: StateFlow<Boolean> = _isRefreshingDiscovery.asStateFlow()

    val downloads: StateFlow<List<DownloadedItemEntity>> = combine(
        dao.getAllDownloads(),
        OfflineDownloadManager.activeDownloadEntities,
        OfflineDownloadManager.downloadProgress
    ) { dbList, activeMap, progressMap ->
        val mergedById = LinkedHashMap<String, DownloadedItemEntity>()
        // 1. Live active in-memory items take priority while actively downloading
        activeMap.values.forEach { activeItem ->
            if (activeItem.downloadStatus != "COMPLETED") {
                val livePct = (progressMap[activeItem.id] ?: activeItem.progressPercent).coerceIn(1, 99)
                mergedById[activeItem.id] = activeItem.copy(progressPercent = livePct)
            }
        }
        // 2. Database items (COMPLETED always wins over any stale in-memory state, followed by DOWNLOADING and PAUSED_ERROR)
        dbList.forEach { dbItem ->
            val isCompletedValid = dbItem.downloadStatus == "COMPLETED" &&
                dbItem.localFilePath.isNotBlank()
            if (isCompletedValid) {
                mergedById[dbItem.id] = dbItem.copy(
                    downloadStatus = "COMPLETED",
                    progressPercent = 100
                )
            } else if (!mergedById.containsKey(dbItem.id)) {
                val isActivelyDownloading = OfflineDownloadManager.isCurrentlyDownloading(dbItem.id)
                val isPausedOrRetryable = dbItem.downloadStatus == "PAUSED_ERROR" ||
                    (dbItem.downloadStatus == "DOWNLOADING" && !isActivelyDownloading)
                if (isActivelyDownloading) {
                    val livePct = (progressMap[dbItem.id] ?: dbItem.progressPercent).coerceIn(1, 99)
                    mergedById[dbItem.id] = dbItem.copy(progressPercent = livePct)
                } else if (isPausedOrRetryable) {
                    val savedPct = dbItem.progressPercent.coerceIn(1, 99)
                    mergedById[dbItem.id] = dbItem.copy(
                        downloadStatus = "PAUSED_ERROR",
                        progressPercent = savedPct,
                        fileSizeLabel = if (dbItem.fileSizeLabel.contains("Resume", ignoreCase = true) ||
                            dbItem.fileSizeLabel.contains("Retry", ignoreCase = true)
                        ) {
                            dbItem.fileSizeLabel
                        } else {
                            "Paused at $savedPct% • Tap Resume to continue"
                        }
                    )
                }
            }
        }
        mergedById.values.sortedByDescending { it.downloadedAt }
    }.flowOn(Dispatchers.IO).stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    val downloadedIds: StateFlow<Set<String>> = dao.getAllDownloads()
        .map { list ->
            list.filter { it.downloadStatus == "COMPLETED" && it.localFilePath.isNotBlank() }
                .map { it.id }
                .toSet()
        }
        .flowOn(Dispatchers.IO)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptySet()
        )

    val downloadingIds: StateFlow<Set<String>> = combine(
        downloads,
        OfflineDownloadManager.downloadProgress
    ) { list, progressMap ->
        val completedSet = list
            .filter { it.downloadStatus == "COMPLETED" || it.progressPercent >= 100 }
            .map { it.id }
            .toSet()
        val liveActive = progressMap.keys.filter { id ->
            id !in completedSet && OfflineDownloadManager.isCurrentlyDownloading(id)
        }
        liveActive.toSet()
    }.flowOn(Dispatchers.Default).stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptySet()
    )

    val watchlistItems: StateFlow<List<WatchlistItemEntity>> = dao.getAllWatchlist()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    val watchlistIds: StateFlow<Set<String>> = watchlistItems
        .map { list -> list.map { it.id }.toSet() }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptySet()
        )

    val firebaseConfig: StateFlow<FirebaseConfigEntity> = dao.getFirebaseConfig()
        .map { it ?: FirebaseConfigEntity() }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = FirebaseConfigEntity()
        )

    private val _hasResolvedInitialAuth = MutableStateFlow(false)
    val hasResolvedInitialAuth: StateFlow<Boolean> = _hasResolvedInitialAuth.asStateFlow()

    private val _optimisticSignedInUser = MutableStateFlow<UserAccountEntity?>(null)

    val currentUser: StateFlow<UserAccountEntity?> = combine(
        authenticationRepository.currentUserFlow,
        _optimisticSignedInUser
    ) { dbUser, optimisticUser ->
        _hasResolvedInitialAuth.value = true
        when {
            dbUser != null && dbUser.isLoggedIn -> dbUser
            optimisticUser != null && optimisticUser.isLoggedIn -> optimisticUser
            else -> null
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = null
    )

    val authSessionState: StateFlow<AuthSessionState> = currentUser
        .map { user ->
            if (user != null && user.isLoggedIn) {
                AuthSessionState.Authenticated(user)
            } else {
                AuthSessionState.Unauthenticated
            }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = AuthSessionState.Unauthenticated
        )

    private val _authError = MutableStateFlow<String?>(null)
    val authError: StateFlow<String?> = _authError.asStateFlow()

    private val _usernameUpdateMessage = MutableStateFlow<String?>(null)
    val usernameUpdateMessage: StateFlow<String?> = _usernameUpdateMessage.asStateFlow()

    private val _googleFallbackMessage = MutableStateFlow<String?>(null)
    val googleFallbackMessage: StateFlow<String?> = _googleFallbackMessage.asStateFlow()

    private val _isAuthLoading = MutableStateFlow(false)
    val isAuthLoading: StateFlow<Boolean> = _isAuthLoading.asStateFlow()

    private val _showGoogleSignInSheet = MutableStateFlow(false)
    val showGoogleSignInSheet: StateFlow<Boolean> = _showGoogleSignInSheet.asStateFlow()

    private val _savedGoogleAccounts = MutableStateFlow<List<UserAccountEntity>>(emptyList())
    val savedGoogleAccounts: StateFlow<List<UserAccountEntity>> = _savedGoogleAccounts.asStateFlow()

    companion object {
        private val isSyncCycleRunning = java.util.concurrent.atomic.AtomicBoolean(false)
        @Volatile
        private var lastSyncCompletedAtMs: Long = 0L
    }

    private val connectivityManager =
        appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager

    private val hasProcessedInitialNetworkAvailable = java.util.concurrent.atomic.AtomicBoolean(false)

    private var pendingOfflineJob: kotlinx.coroutines.Job? = null

    private fun scheduleDebouncedOfflineTransition() {
        if (_isOfflineMode.value) return
        if (pendingOfflineJob?.isActive == true) return
        pendingOfflineJob = viewModelScope.launch(Dispatchers.IO) {
            delay(2_800L)
            val stillOffline = !OfflineDownloadManager.isDeviceOnline(appContext)
            if (stillOffline && !_isOfflineMode.value) {
                updateOfflineState(true)
            }
        }
    }

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            pendingOfflineJob?.cancel()
            pendingOfflineJob = null
            if (_isOfflineMode.value) {
                hasProcessedInitialNetworkAvailable.set(true)
                handleNetworkRestored()
            } else {
                _isOfflineMode.value = false
                // Android always fires a sticky onAvailable immediately after registerDefaultNetworkCallback().
                // Skip duplicate startup sync on that first sticky callback because NeliStartupSyncManager
                // already handles launch hydration cleanly without hammering CPU/network twice.
                val isFirstStickyCallback = hasProcessedInitialNetworkAvailable.compareAndSet(false, true)
                viewModelScope.launch(Dispatchers.IO) {
                    runCatching { OfflineDownloadManager.resumeInterruptedDownloads(appContext, dao) }
                }
                if (!isFirstStickyCallback) {
                    triggerAutomaticBackgroundSync()
                }
            }
        }

        override fun onLost(network: Network) {
            val nowOffline = !OfflineDownloadManager.isDeviceOnline(appContext)
            if (nowOffline) {
                scheduleDebouncedOfflineTransition()
            }
        }

        override fun onUnavailable() {
            scheduleDebouncedOfflineTransition()
        }

        override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
            val hasInternet = networkCapabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) ||
                networkCapabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                networkCapabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) ||
                networkCapabilities.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) ||
                networkCapabilities.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
            if (hasInternet) {
                pendingOfflineJob?.cancel()
                pendingOfflineJob = null
                if (_isOfflineMode.value) {
                    handleNetworkRestored()
                }
            } else {
                scheduleDebouncedOfflineTransition()
            }
        }
    }

    init {
        // Keep ViewModel constructor ultra-fast (<2ms on Main Thread) — move ALL disk, SharedPreferences,
        // JSON parsing, Room, and network init strictly onto Dispatchers.IO so Splash->Home NEVER stalls!
        val initialOffline = !OfflineDownloadManager.isDeviceOnline(appContext)
        if (initialOffline) {
            updateOfflineState(true)
        }
        registerConnectivityMonitor()

        viewModelScope.launch(Dispatchers.IO) {
            com.example.data.NeliTvRepository.preloadOnStartup(appContext)
            com.example.data.AzamResolverRepository.init(appContext)
            refreshConnectivityState()
            MediaContentRepository.initializeAndPrewarmFromCache(appContext)
            MediaContentRepository.loadUserInterests(appContext)
            com.example.data.NeliUserTasteEngine.initialize(appContext)
            com.example.data.NeliStartupSyncManager.startSyncIfNeeded(appContext)
            com.example.data.ComingSoonReminderManager.initialize(appContext)
            NeliAppUpdateManager.initialize(appContext)
            com.example.data.NeliSubscriptionManager.initialize(appContext)
            viewModelScope.launch(Dispatchers.IO) {
                MediaContentRepository.mediaCatalog.collect { catalog ->
                    if (catalog.isNotEmpty()) {
                        com.example.data.ComingSoonReminderManager.checkAndNotifyReleasedReminders(
                            context = appContext,
                            catalog = catalog
                        )
                    }
                }
            }
            try {
                com.example.data.NeliSubscriptionManager.restoreFromDatabaseByDeviceIp(appContext, dao)
            } catch (_: Throwable) {
            }
            try {
                // Restore active FirebaseAuth session into Room if Firebase is already signed in
                authenticationRepository.getCurrentUser()
            } catch (_: Throwable) {
            }
            try {
                _savedGoogleAccounts.value = userManager.getSavedAccounts()
            } catch (_: Throwable) {
            }
            // Hydrate active VIP subscription from Supabase if a phone number is cached locally (works without login)
            try {
                val subNow = com.example.data.NeliSubscriptionManager.subscriptionState.value
                val savedPhone = subNow.phoneNumber.trim()
                if (!com.example.data.NeliSubscriptionManager.isNumberManuallyRemoved(appContext) &&
                    savedPhone.isNotBlank() &&
                    com.example.data.HarakaPayRepository.isValidTzPhoneNumber(
                        com.example.data.HarakaPayRepository.normalizeTzPhoneNumber(savedPhone)
                    )
                ) {
                    val record = NeliSupabaseSyncManager.querySubscriptionByPhone(savedPhone).getOrNull()
                    if (record != null && record.isActive) {
                        com.example.data.NeliSubscriptionManager.activateVerifiedSubscriptionFromSupabase(
                            context = appContext,
                            record = record
                        )
                    }
                }
            } catch (_: Throwable) {
            }
        }

        // Automatically switch active account subscription context & sync Cast user info
        viewModelScope.launch(Dispatchers.IO) {
            var hadLoggedInUser = false
            combine(
                authenticationRepository.currentUserFlow,
                com.example.data.NeliSubscriptionManager.subscriptionState
            ) { user, subState ->
                Pair(user, subState)
            }.collect { (user, subState) ->
                if (user != null && user.email.isNotBlank()) {
                    hadLoggedInUser = true
                    if (!subState.linkedUserEmail.equals(user.email, ignoreCase = true) || subState.requiresPostPaymentAuth) {
                        com.example.data.NeliSubscriptionManager.switchActiveAccount(
                            context = appContext,
                            uid = user.uid,
                            email = user.email,
                            realName = user.realName
                        )
                    }
                } else if (user == null) {
                    if (hadLoggedInUser || subState.linkedUserEmail.isNotBlank() || subState.isFreeForeverAccount) {
                        hadLoggedInUser = false
                        com.example.data.NeliSubscriptionManager.switchActiveAccount(
                            context = appContext,
                            uid = "",
                            email = "",
                            realName = ""
                        )
                    }
                }
                com.example.player.NeliCastManager.syncUserAndSubscriptionInfo(
                    userName = user?.realName.orEmpty(),
                    email = user?.email.orEmpty(),
                    planTitle = if (user != null) subState.planTitle else "",
                    isVerified = user != null && subState.isActiveNow,
                    deviceIp = subState.deviceIpAddress
                )
            }
        }

        // Refresh NeliTv bootstrap & Discovery catalog silently well after startup sync finishes
        // so the first 60 seconds of browsing stay 100% silky smooth with zero duplicate sync churn.
        viewModelScope.launch(Dispatchers.IO) {
            delay(45_000L)
            while (isActive) {
                performAutomaticSyncCycle()
                val refreshSec = com.example.data.NeliTvRepository.bootstrapState.value
                    .refreshIntervalSeconds
                    .coerceIn(900L, 1_800L)
                delay(refreshSec * 1_000L)
            }
        }
    }

    private fun triggerAutomaticBackgroundSync() {
        val now = System.currentTimeMillis()
        if (now - lastSyncCompletedAtMs < 45_000L) return
        viewModelScope.launch(Dispatchers.IO) {
            performAutomaticSyncCycle()
        }
    }

    private suspend fun performAutomaticSyncCycle() = withContext(Dispatchers.IO) {
        if (!isSyncCycleRunning.compareAndSet(false, true)) return@withContext
        try {
            lastSyncCompletedAtMs = System.currentTimeMillis()
            runCatching {
                com.example.data.ChannelsJsonStreamResolver.syncFromGitHub(forceRefresh = false)
            }
            try {
                com.example.data.NeliTvRepository.fetchAppBootstrap(forceRefresh = false)
            } catch (_: Exception) {
                runCatching { com.example.data.AzamResolverRepository.syncResolver(forceRefresh = false) }
                ChannelRepository.refreshLiveChannels()
            }
            MediaContentRepository.syncLocalJsonCatalogWithTmdb(
                context = appContext,
                forceRefresh = false
            )
            com.example.notifications.NeliNotificationScheduler.scheduleAllDailyNotifications(appContext)
            com.example.widget.NeliHomeWidgetProvider.updateAllWidgets(appContext)
            NeliAppUpdateManager.checkForUpdates(appContext, triggeredByUser = false)
        } catch (_: Exception) {
        } finally {
            isSyncCycleRunning.set(false)
        }
    }

    private fun registerConnectivityMonitor() {
        try {
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.N) {
                connectivityManager?.registerDefaultNetworkCallback(networkCallback)
            } else {
                val request = NetworkRequest.Builder()
                    .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                    .build()
                connectivityManager?.registerNetworkCallback(request, networkCallback)
            }
        } catch (_: Exception) {
            try {
                val request = NetworkRequest.Builder()
                    .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                    .build()
                connectivityManager?.registerNetworkCallback(request, networkCallback)
            } catch (_: Exception) {}
        }
    }

    override fun onCleared() {
        super.onCleared()
        try {
            connectivityManager?.unregisterNetworkCallback(networkCallback)
        } catch (_: Exception) {}
    }

    private val isNetworkRecoverySyncRunning = java.util.concurrent.atomic.AtomicBoolean(false)
    @Volatile
    private var lastNetworkRecoveryAtMs: Long = 0L

    private fun handleNetworkRestored() {
        val wasOffline = _isOfflineMode.value
        _isOfflineMode.value = false
        _networkRestoredTick.value = _networkRestoredTick.value + 1L
        com.example.data.NeliPosterRecoveryBus.notifyNetworkRecovered(force = true)
        val isTv = com.example.ui.tv.NeliTvDetector.isTelevision(appContext)
        if (!isTv && autoRedirectedToDownloadsForOffline && _selectedTab.value == BottomNavTab.LIBRARY) {
            _selectedTab.value = BottomNavTab.HOME
        }
        autoRedirectedToDownloadsForOffline = false

        val now = System.currentTimeMillis()
        // Prevent duplicate/infinite sync loops if Android fires multiple rapid network callbacks
        if (!wasOffline && (now - lastNetworkRecoveryAtMs) < 4_500L) {
            return
        }
        if (!isNetworkRecoverySyncRunning.compareAndSet(false, true)) {
            return
        }
        lastNetworkRecoveryAtMs = now

        if (wasOffline) {
            _refreshFeedbackMessage.value = "Back online • Syncing movies, series & Live TV..."
        }
        OfflineDownloadManager.resumeInterruptedDownloads(appContext, dao)
        if (!isTv) {
            com.example.ads.NeliAdManager.onNetworkRestored(appContext)
        }

        // Single-flight automatic recovery sync (movies, series, episodes, Shorts, Live TV & posters)
        viewModelScope.launch(Dispatchers.IO) {
            var cdnSyncedCount = 0
            try {
                withTimeoutOrNull(14_000L) {
                    coroutineScope {
                        val regionJob = async {
                            runCatching {
                                com.example.data.UserLocationManager.resolveRegionSyncForSplash(appContext)
                            }
                        }
                        val cdnJob = async {
                            runCatching {
                                MediaContentRepository.syncCdnCatalogSnapshot(appContext, forceRefresh = true).getOrDefault(0)
                            }.getOrDefault(0)
                        }
                        val localCatalogJob = async {
                            runCatching {
                                MediaContentRepository.syncLocalJsonCatalogWithTmdb(appContext, forceRefresh = true)
                            }
                        }
                        val tmdbJob = async {
                            runCatching { TmdbRepository.refreshTmdbTrendingAndLatest(force = true) }
                        }
                        val azamJob = async {
                            runCatching { com.example.data.AzamResolverRepository.syncResolver(forceRefresh = true) }
                        }
                        val updateJob = async {
                            runCatching { NeliAppUpdateManager.checkForUpdates(appContext, triggeredByUser = false) }
                        }
                        regionJob.await()
                        val liveJob = async {
                            runCatching {
                                com.example.data.ChannelsJsonStreamResolver.syncFromGitHub(forceRefresh = true)
                                ChannelRepository.refreshLiveChannels()
                            }
                        }
                        cdnSyncedCount = cdnJob.await()
                        localCatalogJob.await()
                        tmdbJob.await()
                        azamJob.await()
                        liveJob.await()
                        updateJob.await()
                    }
                }
                if (cdnSyncedCount <= 0 && OfflineDownloadManager.isDeviceOnline(appContext)) {
                    delay(1_800L)
                    withTimeoutOrNull(10_000L) {
                        coroutineScope {
                            async { runCatching { MediaContentRepository.syncLocalJsonCatalogWithTmdb(appContext, forceRefresh = true) } }
                            async { runCatching { TmdbRepository.refreshTmdbTrendingAndLatest(force = true) } }
                            async { runCatching { ChannelRepository.refreshLiveChannels() } }
                        }
                    }
                }
                runCatching { MediaContentRepository.saveDiskCatalogSnapshot(appContext, force = false) }
                lastNetworkRecoveryAtMs = System.currentTimeMillis()
                if (wasOffline && !_isOfflineMode.value) {
                    val count = MediaContentRepository.mediaCatalog.value.size
                    _refreshFeedbackMessage.value = "Online • $count titles ready"
                }
            } catch (_: Exception) {
            } finally {
                isNetworkRecoverySyncRunning.set(false)
            }
        }
    }

    fun updateOfflineState(isOffline: Boolean) {
        val previous = _isOfflineMode.value
        val isTv = com.example.ui.tv.NeliTvDetector.isTelevision(appContext)
        if (isOffline) {
            _isOfflineMode.value = true
            if (!isTv) {
                _selectedMediaId.value = null
                _activeGenrePage.value = null
                autoRedirectedToDownloadsForOffline = true
                _selectedTab.value = BottomNavTab.LIBRARY
                if (!previous) {
                    _refreshFeedbackMessage.value = "Offline mode • Showing your Downloads"
                }
            }
        } else if (previous) {
            handleNetworkRestored()
        } else {
            _isOfflineMode.value = false
        }
    }

    fun refreshConnectivityState() {
        val currentlyOffline = !OfflineDownloadManager.isDeviceOnline(appContext)
        if (currentlyOffline != _isOfflineMode.value) {
            updateOfflineState(currentlyOffline)
        } else if (!currentlyOffline && autoRedirectedToDownloadsForOffline && _selectedTab.value == BottomNavTab.LIBRARY) {
            autoRedirectedToDownloadsForOffline = false
            _selectedTab.value = BottomNavTab.HOME
        }
    }

    private val _activeGenrePage = MutableStateFlow<String?>(null)
    val activeGenrePage: StateFlow<String?> = _activeGenrePage.asStateFlow()

    fun openGenrePage(genreTitle: String?) {
        _activeGenrePage.value = genreTitle?.takeIf { it.isNotBlank() }
    }

    fun closeGenrePage() {
        _activeGenrePage.value = null
    }

    fun toggleUserInterest(interest: String) {
        MediaContentRepository.toggleUserInterest(appContext, interest)
    }

    private val _pendingGenreFilter = MutableStateFlow<String?>(null)
    val pendingGenreFilter: StateFlow<String?> = _pendingGenreFilter.asStateFlow()

    fun openGenreFilter(genreTitle: String?) {
        val clean = genreTitle?.takeIf { it.isNotBlank() }
        _pendingGenreFilter.value = clean
        _activeGenrePage.value = clean
    }

    fun consumeGenreFilter() {
        _pendingGenreFilter.value = null
    }

    private val _homeTopTab = MutableStateFlow("Trending")
    val homeTopTab: StateFlow<String> = _homeTopTab.asStateFlow()

    fun selectHomeTopTab(tab: String) {
        _homeTopTab.value = tab
    }

    private val _pendingLibrarySection = MutableStateFlow<com.example.ui.screens.LibrarySectionTab?>(null)
    val pendingLibrarySection: StateFlow<com.example.ui.screens.LibrarySectionTab?> = _pendingLibrarySection.asStateFlow()

    fun requestLibrarySection(section: com.example.ui.screens.LibrarySectionTab) {
        _pendingLibrarySection.value = section
    }

    fun consumeLibrarySection() {
        _pendingLibrarySection.value = null
    }

    private val _pendingLockedChannelPrompt = MutableStateFlow<LiveChannel?>(null)
    val pendingLockedChannelPrompt: StateFlow<LiveChannel?> = _pendingLockedChannelPrompt.asStateFlow()

    fun requestLockedChannelPrompt(channel: LiveChannel) {
        _pendingLockedChannelPrompt.value = channel
    }

    fun consumeLockedChannelPrompt() {
        _pendingLockedChannelPrompt.value = null
    }

    private val _selectedLanguageFilter = MutableStateFlow("All Languages")
    val selectedLanguageFilter: StateFlow<String> = _selectedLanguageFilter.asStateFlow()

    fun selectLanguageFilter(language: String) {
        _selectedLanguageFilter.value = language
    }

    @Volatile
    private var cameFromMediaDetailsForPlayback: Boolean = false

    fun markPlaybackOriginatedFromDetails(fromDetails: Boolean) {
        cameFromMediaDetailsForPlayback = fromDetails
    }

    fun selectTab(tab: BottomNavTab) {
        _selectedMediaId.value = null
        if (!_isOfflineMode.value) {
            autoRedirectedToDownloadsForOffline = false
        }
        _selectedTab.value = tab
    }

    fun openMediaDetails(mediaId: String?) {
        _selectedMediaId.value = mediaId
        if (!mediaId.isNullOrBlank()) {
            MediaContentRepository.getMediaById(mediaId)?.let { media ->
                com.example.data.NeliUserTasteEngine.recordDetailViewEvent(appContext, media)
            }
        }
    }

    fun navigateBackFromMediaDetails() {
        _selectedMediaId.value = null
    }

    fun onReturnFromWatchPage(watchedChannel: LiveChannel) {
        cameFromMediaDetailsForPlayback = false

        if (watchedChannel.isLiveBroadcast) {
            _selectedMediaId.value = null
            _selectedTab.value = BottomNavTab.LIVE_TV
            return
        }

        val isLocalOfflinePlayback = watchedChannel.id.startsWith("dl_") ||
            watchedChannel.streamUrl.startsWith("file:", ignoreCase = true) ||
            watchedChannel.streamUrl.startsWith("/")
        if (isLocalOfflinePlayback && _selectedTab.value == BottomNavTab.LIBRARY) {
            // Return straight inside the Downloaded Series folder (or Downloads tab) without opening Details
            _selectedMediaId.value = null
            return
        }

        val existingSelectedId = _selectedMediaId.value
        val resolvedMedia = MediaContentRepository.resolveMediaForPlaybackChannel(watchedChannel)
            ?: existingSelectedId?.let { MediaContentRepository.getMediaById(it) }
        val isShortDrama = watchedChannel.isShortDramaChannel || (resolvedMedia?.isVerticalShortDrama == true)
        if (isShortDrama) {
            // Short Dramas NEVER open MediaDetailScreen; keep originating tab (e.g., ShortTV / Search / Genre) intact
            _selectedMediaId.value = null
            return
        }

        // Always return landscape Movie/Series playback to its Portrait Player / Details page
        val targetMediaId = resolvedMedia?.id ?: existingSelectedId
        if (!targetMediaId.isNullOrBlank()) {
            _selectedMediaId.value = targetMediaId
        } else {
            _selectedMediaId.value = null
        }
    }

    fun dismissDownloadBanner() {
        OfflineDownloadManager.dismissBannerMessage()
    }

    /**
     * Downloads a movie or series to the phone's internal storage (`offline_media`) using its streaming link directly.
     * Runs in a persistent background scope so it continues even when the user exits the app.
     */
    fun addDownload(
        media: MediaContent,
        quality: DownloadQualityOption = DownloadQualityOption.STANDARD_480P
    ) {
        if (!media.isDownloadPermitted) return
        val rawDownloadUrl = media.downloadUrl.ifBlank { media.streamUrl }.ifBlank { media.playbackUrl }
        val effectiveDownloadUrl = quality.resolveQualityStreamUrl(rawDownloadUrl, media.qualityUrls)
        if (media.isYoutubeSource && com.example.player.NeliEmbedPlayerHelper.isYoutubeOrEmbedNeliUrl(effectiveDownloadUrl)) {
            return
        }
        val guaranteedPoster = MediaContentRepository.resolveGuaranteedMediaImageUrl(
            media.posterUrl,
            media.backdropUrl,
            effectiveDownloadUrl
        )
        val guaranteedBackdrop = MediaContentRepository.resolveGuaranteedMediaImageUrl(
            media.backdropUrl,
            media.posterUrl,
            effectiveDownloadUrl
        )
        val item = DownloadedItemEntity(
            id = media.id,
            title = if (media.narrated && media.narrationLanguage.isNotBlank()) {
                "${media.title} (${media.narrationLanguage})"
            } else {
                media.title
            },
            type = media.type,
            posterUrl = guaranteedPoster,
            backdropUrl = guaranteedBackdrop,
            streamUrl = ChannelRepository.normalizeDashStreamUrl(effectiveDownloadUrl),
            genre = media.primaryGenre,
            duration = media.duration,
            rating = media.rating,
            fileSizeLabel = "Starting ${quality.resolutionBadge} download • 1%",
            downloadStatus = "DOWNLOADING",
            progressPercent = 1
        )
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { com.example.data.NeliUserTasteEngine.recordDownloadEvent(appContext, media) }
        }
        OfflineDownloadManager.enqueueBackgroundDownload(
            context = appContext,
            dao = dao,
            item = item
        )
    }

    /**
     * Downloads an episode to the phone's internal storage (`offline_media`) using its streaming link directly.
     * Runs in a persistent background scope so it continues even when the user exits the app.
     */
    fun addEpisodeDownload(
        episode: EpisodeItem,
        seriesTitle: String,
        seriesPoster: String,
        quality: DownloadQualityOption = DownloadQualityOption.STANDARD_480P
    ) {
        if (!episode.isDownloadPermitted) return
        val rawDownloadUrl = episode.downloadUrl.ifBlank { episode.streamUrl }.ifBlank { episode.playbackUrl }
        val effectiveDownloadUrl = quality.resolveQualityStreamUrl(rawDownloadUrl, episode.qualityUrls)
        if (episode.isYoutubeSource && com.example.player.NeliEmbedPlayerHelper.isYoutubeOrEmbedNeliUrl(effectiveDownloadUrl)) {
            return
        }
        val poster = MediaContentRepository.resolveGuaranteedMediaImageUrl(
            episode.stillPath,
            seriesPoster,
            effectiveDownloadUrl
        )
        val item = DownloadedItemEntity(
            id = episode.id,
            title = "$seriesTitle • S${episode.seasonNumber}E${episode.episodeNumber}: ${episode.name}",
            type = "series",
            posterUrl = poster,
            backdropUrl = poster,
            streamUrl = ChannelRepository.normalizeDashStreamUrl(effectiveDownloadUrl),
            genre = if (episode.narrated) "Series • ${episode.narrationLanguage}" else "Series",
            duration = episode.durationLabel,
            rating = "HD",
            fileSizeLabel = "Starting ${quality.resolutionBadge} download • 1%",
            downloadStatus = "DOWNLOADING",
            progressPercent = 1
        )
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                com.example.data.NeliUserTasteEngine.recordDownloadSignalByMeta(
                    context = appContext,
                    id = episode.seriesId.ifBlank { episode.id },
                    title = seriesTitle,
                    genre = if (episode.narrated) "Series ${episode.narrationLanguage}" else "Series",
                    isSeries = true
                )
            }
        }
        OfflineDownloadManager.enqueueBackgroundDownload(
            context = appContext,
            dao = dao,
            item = item
        )
    }

    /**
     * Enqueues multiple Series episodes for simultaneous background multi-download.
     */
    fun addMultipleEpisodeDownloads(
        episodes: List<EpisodeItem>,
        seriesTitle: String,
        seriesPoster: String
    ) {
        val entities = episodes
            .filter { ep ->
                ep.isDownloadPermitted &&
                    !(ep.isYoutubeSource && com.example.player.NeliEmbedPlayerHelper.isYoutubeOrEmbedNeliUrl(
                        ep.downloadUrl.ifBlank { ep.streamUrl }.ifBlank { ep.playbackUrl }
                    ))
            }
            .map { episode ->
            val effectiveDownloadUrl = episode.downloadUrl.ifBlank { episode.streamUrl }.ifBlank { episode.playbackUrl }
            val poster = MediaContentRepository.resolveGuaranteedMediaImageUrl(
                episode.stillPath,
                seriesPoster,
                effectiveDownloadUrl
            )
            DownloadedItemEntity(
                id = episode.id,
                title = "$seriesTitle • S${episode.seasonNumber}E${episode.episodeNumber}: ${episode.name}",
                type = "series",
                posterUrl = poster,
                backdropUrl = poster,
                streamUrl = ChannelRepository.normalizeDashStreamUrl(effectiveDownloadUrl),
                genre = if (episode.narrated) "Series • ${episode.narrationLanguage}" else "Series",
                duration = episode.durationLabel,
                rating = "HD",
                fileSizeLabel = "Starting turbo download • 1%",
                downloadStatus = "DOWNLOADING",
                progressPercent = 1
            )
        }
        if (entities.isEmpty()) return
        OfflineDownloadManager.enqueueMultipleBackgroundDownloads(
            context = appContext,
            dao = dao,
            items = entities
        )
    }

    fun retryDownload(item: DownloadedItemEntity) {
        OfflineDownloadManager.retryDownload(
            context = appContext,
            dao = dao,
            item = item
        )
    }

    fun pauseDownload(id: String) {
        OfflineDownloadManager.pauseDownload(
            context = appContext,
            dao = dao,
            id = id
        )
    }

    fun cancelDownload(id: String) {
        viewModelScope.launch {
            OfflineDownloadManager.deleteOfflineDownload(dao, id, appContext)
        }
    }

    fun deleteDownload(id: String) {
        viewModelScope.launch {
            OfflineDownloadManager.deleteOfflineDownload(dao, id, appContext)
        }
    }

    fun deleteAllDownloads() {
        viewModelScope.launch {
            val all = runCatching { dao.getAllDownloads().first() }.getOrDefault(emptyList())
            all.forEach { item ->
                OfflineDownloadManager.deleteOfflineDownload(dao, item.id, appContext)
            }
        }
    }

    fun toggleWatchlist(media: MediaContent) {
        viewModelScope.launch {
            if (dao.isInWatchlist(media.id)) {
                dao.deleteWatchlistById(media.id)
            } else {
                com.example.data.NeliUserTasteEngine.recordWatchlistEvent(appContext, media)
                dao.insertWatchlist(
                    WatchlistItemEntity(
                        id = media.id,
                        title = media.title,
                        type = media.type,
                        posterUrl = media.posterUrl,
                        streamUrl = media.streamUrl,
                        genre = media.genre,
                        duration = media.duration,
                        rating = media.rating
                    )
                )
            }
        }
    }

    fun removeWatchlistById(mediaId: String) {
        viewModelScope.launch {
            dao.deleteWatchlistById(mediaId)
        }
    }

    fun toggleChannelFavorite(channel: LiveChannel) {
        viewModelScope.launch {
            if (dao.isInWatchlist(channel.id)) {
                dao.deleteWatchlistById(channel.id)
            } else {
                dao.insertWatchlist(
                    WatchlistItemEntity(
                        id = channel.id,
                        title = channel.name,
                        type = "live",
                        posterUrl = channel.thumbnailUrl,
                        streamUrl = channel.streamUrl,
                        genre = channel.category,
                        duration = "LIVE",
                        rating = "LIVE"
                    )
                )
            }
        }
    }

    private var hasAttemptedActivityAutoSignIn = false

    fun attemptAutoGoogleSignInIfNeeded(uiContext: Context) {
        if (hasAttemptedActivityAutoSignIn) return
        hasAttemptedActivityAutoSignIn = true
        viewModelScope.launch {
            userManager.signInWithGoogleAutoOrPrimaryAccount(
                uiContext = uiContext,
                forceInteractive = false
            )
        }
    }

    /**
     * Triggers real interactive Google Sign-In via Android CredentialManager + Firebase Auth.
     */
    fun signInWithGoogle(uiContext: Context = appContext) {
        if (_isAuthLoading.value) return
        viewModelScope.launch {
            _isAuthLoading.value = true
            _authError.value = null
            _googleFallbackMessage.value = null
            try {
                val result = authenticationRepository.signInWithGoogle(
                    uiContext = uiContext,
                    forceInteractive = true
                )
                when (result) {
                    is GoogleAutoSignInResult.Success -> {
                        _optimisticSignedInUser.value = result.account
                        _showGoogleSignInSheet.value = false
                        _googleFallbackMessage.value = null
                        _authError.value = null
                        _savedGoogleAccounts.value = userManager.getSavedAccounts()
                        NeliSubscriptionManager.switchActiveAccount(
                            context = appContext,
                            uid = result.account.uid,
                            email = result.account.email,
                            realName = result.account.realName
                        )
                    }
                    is GoogleAutoSignInResult.PromptGoogleAccountSelection -> {
                        _savedGoogleAccounts.value = result.savedAccounts
                        _showGoogleSignInSheet.value = true
                        _googleFallbackMessage.value = null
                        _authError.value = null
                    }
                    is GoogleAutoSignInResult.Cancelled -> {
                        _showGoogleSignInSheet.value = false
                        _googleFallbackMessage.value = null
                        _authError.value = null
                    }
                    is GoogleAutoSignInResult.UseEmailFallback -> {
                        _savedGoogleAccounts.value = userManager.getSavedAccounts()
                        _showGoogleSignInSheet.value = false
                        _authError.value = result.reasonMessage
                    }
                }
            } catch (ce: kotlinx.coroutines.CancellationException) {
                throw ce
            } catch (e: Throwable) {
                _authError.value = e.localizedMessage
                    ?: "Google Sign-In failed. Please check your internet connection and try again."
            } finally {
                _isAuthLoading.value = false
            }
        }
    }

    /**
     * Launches real CredentialManager Google Sign-In account selector so user chooses and authenticates a Google account.
     */
    fun chooseGoogleAccount(uiContext: Context = appContext) {
        signInWithGoogle(uiContext)
    }

    fun completeGoogleSignIn(
        email: String = "",
        displayName: String = "",
        uiContext: Context = appContext
    ) {
        val cleanEmail = email.trim().lowercase()
        if (cleanEmail.isNotBlank()) {
            viewModelScope.launch {
                val switched = authenticationRepository.switchActiveSession(cleanEmail).getOrNull()
                if (switched != null) {
                    _optimisticSignedInUser.value = switched
                    _showGoogleSignInSheet.value = false
                    _authError.value = null
                    _savedGoogleAccounts.value = userManager.getSavedAccounts()
                    NeliSubscriptionManager.switchActiveAccount(
                        context = appContext,
                        uid = switched.uid,
                        email = switched.email,
                        realName = switched.realName
                    )
                    return@launch
                }
                signInWithGoogle(uiContext)
            }
            return
        }
        signInWithGoogle(uiContext)
    }

    fun dismissGoogleSignInSheet() {
        _showGoogleSignInSheet.value = false
    }

    fun signUpUser(realName: String, email: String, password: String) {
        viewModelScope.launch {
            _isAuthLoading.value = true
            _authError.value = null
            _googleFallbackMessage.value = null
            val result = authenticationRepository.registerWithEmailAndPassword(
                realName = realName,
                email = email,
                password = password
            )
            _isAuthLoading.value = false
            result.onSuccess { user ->
                com.example.data.NeliSubscriptionManager.switchActiveAccount(
                    context = appContext,
                    uid = user.uid,
                    email = user.email,
                    realName = user.realName
                )
            }.onFailure { err ->
                _authError.value = err.message ?: "Unable to create account."
            }
        }
    }

    fun signInUser(email: String, password: String) {
        viewModelScope.launch {
            _isAuthLoading.value = true
            _authError.value = null
            _googleFallbackMessage.value = null
            val result = authenticationRepository.signInWithEmailAndPassword(
                email = email,
                password = password
            )
            _isAuthLoading.value = false
            result.onSuccess { user ->
                com.example.data.NeliSubscriptionManager.switchActiveAccount(
                    context = appContext,
                    uid = user.uid,
                    email = user.email,
                    realName = user.realName
                )
            }.onFailure { err ->
                _authError.value = err.message ?: "Invalid email/username or password."
            }
        }
    }

    fun signInAsGuest(guestName: String) {
        viewModelScope.launch {
            _isAuthLoading.value = true
            _authError.value = null
            _googleFallbackMessage.value = null
            val result = authenticationRepository.signInAsGuest(guestName)
            _isAuthLoading.value = false
            result.onSuccess { user ->
                com.example.data.NeliSubscriptionManager.switchActiveAccount(
                    context = appContext,
                    uid = user.uid,
                    email = user.email,
                    realName = user.realName
                )
            }.onFailure { err ->
                _authError.value = err.message ?: "Tafadhali andika jina lako (angalau herufi 2)."
            }
        }
    }

    fun updateUsername(newUsername: String) {
        viewModelScope.launch {
            _isAuthLoading.value = true
            _authError.value = null
            _usernameUpdateMessage.value = null
            val result = authenticationRepository.updateUsername(newUsername)
            _isAuthLoading.value = false
            result.onSuccess { updated ->
                _savedGoogleAccounts.value = userManager.getSavedAccounts()
                _usernameUpdateMessage.value = "Username updated to \"${updated.realName}\" & synced to Firebase!"
            }.onFailure { err ->
                _authError.value = err.message ?: "Unable to update username."
            }
        }
    }

    fun clearUsernameUpdateMessage() {
        _usernameUpdateMessage.value = null
    }

    fun signInWithPhone(phoneNumber: String, realName: String = "", password: String = "") {
        viewModelScope.launch {
            _isAuthLoading.value = true
            _authError.value = null
            _googleFallbackMessage.value = null
            val result = authenticationRepository.signInOrRegisterWithPhoneNumber(
                phoneNumber = phoneNumber,
                realName = realName,
                password = password
            )
            _isAuthLoading.value = false
            result.onSuccess { user ->
                val cleanPhone = phoneNumber.filter { it.isDigit() }
                NeliSubscriptionManager.switchActiveAccount(
                    context = appContext,
                    uid = user.uid,
                    email = user.email,
                    realName = user.realName
                )
                // Automatically restore active VIP subscription from Supabase for this phone number
                viewModelScope.launch(Dispatchers.IO) {
                    val subResult = NeliSupabaseSyncManager.querySubscriptionByPhone(cleanPhone)
                    subResult.onSuccess { record ->
                        if (record != null && record.isActive) {
                            NeliSubscriptionManager.activateVerifiedSubscriptionFromSupabase(appContext, record)
                        }
                    }
                }
            }.onFailure { err ->
                _authError.value = err.message ?: "Haikuweza kuingia kwa namba ya simu."
            }
        }
    }

    fun signUpWithPhone(username: String, phoneNumber: String, password: String) {
        viewModelScope.launch {
            _isAuthLoading.value = true
            _authError.value = null
            _googleFallbackMessage.value = null
            val result = authenticationRepository.signUpWithPhoneNumber(
                username = username,
                phoneNumber = phoneNumber,
                password = password
            )
            _isAuthLoading.value = false
            result.onSuccess { user ->
                val cleanPhone = phoneNumber.filter { it.isDigit() }
                NeliSubscriptionManager.switchActiveAccount(
                    context = appContext,
                    uid = user.uid,
                    email = user.email,
                    realName = user.realName
                )
                if (cleanPhone.length >= 9) {
                    viewModelScope.launch(Dispatchers.IO) {
                        val subResult = NeliSupabaseSyncManager.querySubscriptionByPhone(cleanPhone)
                        subResult.onSuccess { record ->
                            if (record != null && record.isActive) {
                                NeliSubscriptionManager.activateVerifiedSubscriptionFromSupabase(appContext, record)
                            }
                        }
                    }
                }
            }.onFailure { err ->
                _authError.value = err.message ?: "Unable to create phone account."
            }
        }
    }

    fun signInWithPhoneCredentials(phoneOrUsername: String, password: String) {
        viewModelScope.launch {
            _isAuthLoading.value = true
            _authError.value = null
            _googleFallbackMessage.value = null
            val result = authenticationRepository.signInWithPhoneNumber(
                phoneOrUsername = phoneOrUsername,
                password = password
            )
            _isAuthLoading.value = false
            result.onSuccess { user ->
                val cleanPhone = user.email.substringBefore("@").filter { it.isDigit() }
                NeliSubscriptionManager.switchActiveAccount(
                    context = appContext,
                    uid = user.uid,
                    email = user.email,
                    realName = user.realName
                )
                if (cleanPhone.length >= 9) {
                    viewModelScope.launch(Dispatchers.IO) {
                        val subResult = NeliSupabaseSyncManager.querySubscriptionByPhone(cleanPhone)
                        subResult.onSuccess { record ->
                            if (record != null && record.isActive) {
                                NeliSubscriptionManager.activateVerifiedSubscriptionFromSupabase(appContext, record)
                            }
                        }
                    }
                }
            }.onFailure { err ->
                _authError.value = err.message ?: "Invalid phone/username or password."
            }
        }
    }

    fun trySilentGoogleAutoSignIn(uiContext: Context) {
        attemptAutoGoogleSignInIfNeeded(uiContext)
    }

    fun signOutUser() {
        viewModelScope.launch {
            _optimisticSignedInUser.value = null
            _authError.value = null
            _googleFallbackMessage.value = null
            authenticationRepository.signOut()
            com.example.data.NeliSubscriptionManager.switchActiveAccount(
                context = appContext,
                uid = "",
                email = "",
                realName = ""
            )
            try {
                _savedGoogleAccounts.value = userManager.getSavedAccounts()
            } catch (_: Throwable) {
            }
        }
    }

    fun clearAuthError() {
        _authError.value = null
        _googleFallbackMessage.value = null
    }

    fun updateNetworkPreferences(networkMode: String, allowMobileData: Boolean) {
        viewModelScope.launch {
            val current = firebaseConfig.value
            dao.saveFirebaseConfig(
                current.copy(
                    networkMode = networkMode,
                    allowMobileData = allowMobileData,
                    updatedAt = System.currentTimeMillis()
                )
            )
        }
    }

    fun refreshCatalog() {
        viewModelScope.launch {
            val apiKey = AuthRepository.resolveApiKey(appContext)
            MediaContentRepository.syncFromFirebaseEndpoint(
                databaseUrl = MediaContentRepository.DEFAULT_DATABASE_URL,
                apiKey = apiKey,
                projectId = MediaContentRepository.DEFAULT_PROJECT_ID,
                forceRefresh = true
            )
            com.example.widget.NeliHomeWidgetProvider.updateAllWidgets(appContext)
        }
    }

    /**
     * Explicit user-triggered shuffle/rotation on Explore shelves.
     */
    fun rotateDiscoveryMovies() {
        MediaContentRepository.rotateMovieCatalogOrder()
    }

    /**
     * Responsive 3-second Pull-to-Refresh handler:
     * - Detects offline immediately and informs user without stalling.
     * - Spins smoothly for 3 seconds while refreshing Cloudflare CDN catalog, live new-content pages,
     *   TMDB Trending/Latest, Live TV channels, cloud app config/notifications, and app updates in parallel.
     * - Surfaces newly added content immediately on the Homepage and rotates visible shelves.
     */
    fun refreshDiscoveryCatalog(forceNetworkSync: Boolean = true) {
        if (!forceNetworkSync) {
            viewModelScope.launch(Dispatchers.IO) {
                try {
                    withTimeoutOrNull(6_000L) {
                        MediaContentRepository.syncCdnCatalogSnapshot(appContext, forceRefresh = false)
                    }
                } catch (_: Exception) {
                }
            }
            return
        }
        if (_isRefreshingDiscovery.value) return
        _isRefreshingDiscovery.value = true
        refreshConnectivityState()
        viewModelScope.launch(Dispatchers.IO) {
            val startedAt = System.currentTimeMillis()
            val minPullRefreshSpinMs = 3_000L
            val beforeSnapshot = MediaContentRepository.mediaCatalog.value
            val beforeIds = beforeSnapshot.asSequence().map { it.id }.toHashSet()
            try {
                if (!OfflineDownloadManager.isDeviceOnline(appContext)) {
                    delay(900L)
                    updateOfflineState(true)
                    _refreshFeedbackMessage.value = "You're offline • Connect Wi-Fi or Data to refresh"
                    return@launch
                }

                withTimeoutOrNull(7_500L) {
                    coroutineScope {
                        val cdnSyncJob = async {
                            withTimeoutOrNull(5_500L) {
                                runCatching {
                                    MediaContentRepository.syncCdnCatalogSnapshot(appContext, forceRefresh = true).getOrDefault(0)
                                }.getOrDefault(0)
                            } ?: 0
                        }
                        val liveNewContentJob = async {
                            withTimeoutOrNull(5_500L) {
                                runCatching {
                                    MediaContentRepository.syncMoreHongniuPages(pagesToFetch = 2, pageSize = 40)
                                }
                            }
                        }
                        val tmdbJob = async {
                            withTimeoutOrNull(4_000L) {
                                runCatching { TmdbRepository.refreshTmdbTrendingAndLatest(force = true) }
                            }
                        }
                        val channelsJob = async {
                            withTimeoutOrNull(4_500L) {
                                runCatching {
                                    com.example.data.ChannelsJsonStreamResolver.syncFromGitHub(forceRefresh = true)
                                    ChannelRepository.refreshLiveChannels()
                                }
                            }
                        }
                        val cloudConfigJob = async {
                            withTimeoutOrNull(4_000L) {
                                runCatching {
                                    com.example.data.NeliFirebaseSyncManager.refreshFromCloudNow(appContext)
                                }
                            }
                        }
                        val updateJob = async {
                            withTimeoutOrNull(4_000L) {
                                runCatching { NeliAppUpdateManager.checkForUpdates(appContext, triggeredByUser = false) }
                            }
                        }
                        cdnSyncJob.await()
                        liveNewContentJob.await()
                        tmdbJob.await()
                        channelsJob.await()
                        cloudConfigJob.await()
                        updateJob.await()
                    }
                }

                // Rotate catalog order so fresh & newly added content surfaces right away on the Homepage
                MediaContentRepository.rotateMovieCatalogOrder()
                runCatching { MediaContentRepository.saveDiskCatalogSnapshot(appContext, force = true) }
                runCatching { com.example.widget.NeliHomeWidgetProvider.updateAllWidgets(appContext) }

                val elapsed = System.currentTimeMillis() - startedAt
                if (elapsed < minPullRefreshSpinMs) {
                    delay(minPullRefreshSpinMs - elapsed)
                }

                val afterSnapshot = MediaContentRepository.mediaCatalog.value
                val newlyAddedCount = afterSnapshot.count { it.id !in beforeIds }
                _refreshFeedbackMessage.value = if (newlyAddedCount > 0) {
                    "+$newlyAddedCount new titles added • Homepage updated"
                } else {
                    "Homepage & app data refreshed • ${afterSnapshot.size} titles ready"
                }
            } catch (_: Exception) {
                val elapsed = System.currentTimeMillis() - startedAt
                if (elapsed < minPullRefreshSpinMs) {
                    delay(minPullRefreshSpinMs - elapsed)
                }
                MediaContentRepository.rotateMovieCatalogOrder()
                _refreshFeedbackMessage.value = "Homepage refreshed"
            } finally {
                _isRefreshingDiscovery.value = false
            }
        }
    }

    /**
     * Fast Pull-to-Refresh handler for the Live TV screen (never stalls on dead legacy hosts).
     */
    fun refreshLiveTvFeed() {
        if (_isRefreshingLiveTv.value) return
        _isRefreshingLiveTv.value = true
        refreshConnectivityState()

        viewModelScope.launch(Dispatchers.IO) {
            val startedAt = System.currentTimeMillis()
            try {
                if (!OfflineDownloadManager.isDeviceOnline(appContext)) {
                    delay(350L)
                    updateOfflineState(true)
                    _refreshFeedbackMessage.value = "You're offline • Live TV needs internet"
                    return@launch
                }

                withTimeoutOrNull(5_000L) {
                    coroutineScope {
                        val azamJob = async {
                            withTimeoutOrNull(3_500L) {
                                runCatching { com.example.data.AzamResolverRepository.syncResolver(forceRefresh = true) }
                            }
                        }
                        val liveJob = async {
                            withTimeoutOrNull(4_000L) {
                                runCatching {
                                    com.example.data.ChannelsJsonStreamResolver.syncFromGitHub(forceRefresh = true)
                                    ChannelRepository.refreshLiveChannels()
                                }
                            }
                        }
                        azamJob.await()
                        liveJob.await()
                    }
                }
                val elapsed = System.currentTimeMillis() - startedAt
                if (elapsed < 450L) delay(450L - elapsed)
                _refreshFeedbackMessage.value = "Live TV updated • ${ChannelRepository.liveChannelsFlow.value.size} channels"
            } catch (_: Exception) {
            } finally {
                _isRefreshingLiveTv.value = false
            }
        }
    }
}
