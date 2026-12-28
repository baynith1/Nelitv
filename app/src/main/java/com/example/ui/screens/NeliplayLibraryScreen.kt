package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkRemove
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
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
import com.example.data.ContinueWatchingEntry
import com.example.data.MediaContentRepository
import com.example.data.NeliWatchProgressManager
import com.example.data.UserMediaRating
import com.example.data.local.DownloadedItemEntity
import com.example.data.local.WatchlistItemEntity
import com.example.model.MediaContent
import com.example.ui.theme.NeliBackground
import com.example.ui.theme.NeliBorder
import com.example.ui.theme.NeliGenreCyan
import com.example.ui.theme.NeliGold
import com.example.ui.theme.NeliLogoButtonBrush
import com.example.ui.theme.NeliLogoGradientBrush
import com.example.ui.theme.NeliMagenta
import com.example.ui.theme.NeliNeonCyan
import com.example.ui.theme.NeliSurface
import com.example.ui.theme.NeliSurfaceVariant
import com.example.ui.theme.NeliTextPrimary
import com.example.ui.theme.NeliTextSecondary
import com.example.ui.tv.tvGeminiFocusable

enum class LibrarySectionTab(val label: String) {
    DOWNLOADS("Downloads"),
    WATCHED("Watched"),
    MY_LIST("My List"),
    MORE("More")
}

/**
 * Neliplay Movie Library Screen:
 * Combines Offline Downloads (with Series Folders & Save-to-Phone %), Watched History / Continue Watching,
 * Saved My List movies, and More (User Star Ratings, Offline Storage Summary, & Curated Picks).
 */
@Composable
fun NeliplayLibraryScreen(
    selectedSection: LibrarySectionTab,
    onSelectSection: (LibrarySectionTab) -> Unit,
    downloads: List<DownloadedItemEntity>,
    downloadProgress: Map<String, Int>,
    downloadedIds: Set<String>,
    downloadingIds: Set<String>,
    watchlist: List<WatchlistItemEntity>,
    mediaCatalog: List<MediaContent>,
    isOfflineMode: Boolean,
    isTvDevice: Boolean = false,
    downloadBannerMessage: String?,
    onDismissBanner: () -> Unit,
    onStartQuickDownload: (MediaContent) -> Unit,
    onPauseDownload: (String) -> Unit,
    onRetryDownload: (DownloadedItemEntity) -> Unit,
    onCancelDownload: (String) -> Unit,
    onPlayDownloaded: (DownloadedItemEntity) -> Unit,
    onPlayQuickMediaOffline: (MediaContent) -> Unit,
    onDeleteDownload: (String) -> Unit,
    onResumeContinueWatching: (ContinueWatchingEntry) -> Unit,
    onOpenWatchlistItem: (WatchlistItemEntity) -> Unit,
    onRemoveWatchlistItem: (WatchlistItemEntity) -> Unit,
    onOpenMediaDetails: (MediaContent) -> Unit,
    onExploreMovies: () -> Unit,
    onPickLocalVideos: () -> Unit = {},
    onRetryOnline: () -> Unit = {},
    openedSeriesFolderKey: String? = null,
    onOpenedSeriesFolderKeyChange: ((String?) -> Unit)? = null,
    downloadsListState: androidx.compose.foundation.lazy.LazyListState = androidx.compose.foundation.lazy.rememberLazyListState(),
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val continueAll by NeliWatchProgressManager.continueWatching.collectAsState()
    val userRatings by NeliWatchProgressManager.userRatings.collectAsState()

    val midnightIds = remember(mediaCatalog) {
        mediaCatalog.asSequence()
            .filter { MediaContentRepository.isMidnightMedia(it) }
            .map { it.id }
            .toSet()
    }
    LaunchedEffect(midnightIds.size) {
        if (midnightIds.isNotEmpty()) {
            NeliWatchProgressManager.purgeMidnightHistory(context)
        }
    }

    val safeContinueAll = remember(continueAll, midnightIds) {
        continueAll.filter { entry ->
            entry.id !in midnightIds &&
                entry.seriesId !in midnightIds &&
                !NeliWatchProgressManager.isMidnightEntry(entry)
        }
    }
    val watchedMovies = remember(safeContinueAll) { safeContinueAll.filter { !it.isLiveBroadcast } }
    val watchedLive = remember(safeContinueAll) { safeContinueAll.filter { it.isLiveBroadcast } }
    val completedDownloadsCount = remember(downloads) {
        downloads.count { it.downloadStatus == "COMPLETED" }
    }

    val cutoutTop = WindowInsets.displayCutout.asPaddingValues().calculateTopPadding()
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val safeTop = if (isTvDevice) 8.dp else maxOf(cutoutTop, statusTop, 20.dp) + 8.dp

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(NeliBackground)
            .testTag("neliplay_library_screen")
    ) {
        // Library Header + Segmented Pill Navigation
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = safeTop, start = 16.dp, end = 16.dp, bottom = 10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "My Library",
                        color = NeliTextPrimary,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Black,
                        letterSpacing = (-0.4).sp
                    )
                    Text(
                        text = "$completedDownloadsCount downloads • ${watchedMovies.size} watched • ${watchlist.size} saved",
                        color = NeliTextSecondary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium
                    )
                }

                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(NeliSurfaceVariant)
                        .border(1.dp, NeliBorder, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.VideoLibrary,
                        contentDescription = "Library",
                        tint = NeliMagenta,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            if (isOfflineMode) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color(0xFF23180E))
                        .border(1.dp, Color(0xFFFFB74D).copy(alpha = 0.55f), RoundedCornerShape(14.dp))
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                        .testTag("library_offline_banner"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.CloudOff,
                        contentDescription = "Offline Mode",
                        tint = Color(0xFFFFB74D),
                        modifier = Modifier.size(20.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "You're Offline",
                            color = Color.White,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Text(
                            text = "Watch your downloads here or turn on Wi-Fi / Data",
                            color = Color(0xFFD6C7B8),
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Row(
                        modifier = Modifier
                            .height(48.dp)
                            .clip(RoundedCornerShape(24.dp))
                            .background(NeliLogoButtonBrush)
                            .clickable(onClick = onRetryOnline)
                            .padding(horizontal = 14.dp)
                            .testTag("library_go_online_button"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Wifi,
                            contentDescription = "Go Online",
                            tint = Color.White,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "Go Online",
                            color = Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                }
            }

            if (!isTvDevice) {
                com.example.ads.NeliUnityBannerAd(
                    adTag = "library_top_above_tabs",
                    modifier = Modifier.fillMaxWidth()
                )
            }

            // Segmented Tabs: Downloads | Watched | My List | More
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                items(LibrarySectionTab.entries) { section ->
                    val isSelected = selectedSection == section
                    val countBadge = when (section) {
                        LibrarySectionTab.DOWNLOADS -> downloads.size
                        LibrarySectionTab.WATCHED -> watchedMovies.size
                        LibrarySectionTab.MY_LIST -> watchlist.size
                        LibrarySectionTab.MORE -> userRatings.size
                    }
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .then(
                                if (isSelected) {
                                    Modifier.background(NeliLogoButtonBrush)
                                } else {
                                    Modifier
                                        .background(NeliSurfaceVariant)
                                        .border(1.dp, NeliBorder, RoundedCornerShape(50))
                                }
                            )
                            .tvGeminiFocusable(shape = RoundedCornerShape(50))
                            .clickable { onSelectSection(section) }
                            .padding(horizontal = 14.dp, vertical = 9.dp)
                            .testTag("library_tab_${section.name.lowercase()}"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = section.label,
                            color = if (isSelected) Color.White else NeliTextPrimary,
                            fontSize = 13.sp,
                            fontWeight = if (isSelected) FontWeight.ExtraBold else FontWeight.SemiBold
                        )
                        if (countBadge > 0) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(
                                        if (isSelected) Color.Black.copy(alpha = 0.28f)
                                        else NeliMagenta.copy(alpha = 0.2f)
                                    )
                                    .padding(horizontal = 6.dp, vertical = 1.dp)
                            ) {
                                Text(
                                    text = countBadge.toString(),
                                    color = if (isSelected) Color.White else NeliMagenta,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.ExtraBold
                                )
                            }
                        }
                    }
                }
            }
        }

        // Section Content
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        ) {
            when (selectedSection) {
                LibrarySectionTab.DOWNLOADS -> {
                    DownloadTabContent(
                        downloads = downloads,
                        downloadProgress = downloadProgress,
                        downloadedIds = downloadedIds,
                        downloadingIds = downloadingIds,
                        mediaCatalog = mediaCatalog,
                        watchlist = watchlist,
                        isOfflineMode = isOfflineMode,
                        downloadBannerMessage = downloadBannerMessage,
                        onDismissBanner = onDismissBanner,
                        onStartQuickDownload = onStartQuickDownload,
                        onPauseDownload = onPauseDownload,
                        onRetryDownload = onRetryDownload,
                        onCancelDownload = onCancelDownload,
                        onPlayDownloaded = onPlayDownloaded,
                        onPlayQuickMediaOffline = onPlayQuickMediaOffline,
                        onDeleteDownload = onDeleteDownload,
                        onPickLocalVideos = onPickLocalVideos,
                        externalOpenedSeriesFolderKey = openedSeriesFolderKey,
                        onOpenedSeriesFolderKeyChange = onOpenedSeriesFolderKeyChange,
                        listState = downloadsListState
                    )
                }

                LibrarySectionTab.WATCHED -> {
                    LibraryWatchedSection(
                        watchedMovies = watchedMovies,
                        watchedLive = watchedLive,
                        onResume = onResumeContinueWatching,
                        onRemove = { id ->
                            NeliWatchProgressManager.removeContinueWatching(context, id)
                        },
                        onClearAllHistory = {
                            NeliWatchProgressManager.clearAllWatchHistory(context)
                        },
                        onExploreMovies = onExploreMovies
                    )
                }

                LibrarySectionTab.MY_LIST -> {
                    LibraryMyListSection(
                        watchlist = watchlist,
                        onOpenItem = onOpenWatchlistItem,
                        onRemoveItem = onRemoveWatchlistItem,
                        onExploreMovies = onExploreMovies
                    )
                }

                LibrarySectionTab.MORE -> {
                    LibraryMoreSection(
                        completedDownloadsCount = completedDownloadsCount,
                        activeDownloadsCount = downloadingIds.size,
                        watchedCount = watchedMovies.size,
                        watchlistCount = watchlist.size,
                        userRatings = userRatings,
                        mediaCatalog = mediaCatalog,
                        onOpenDownloads = { onSelectSection(LibrarySectionTab.DOWNLOADS) },
                        onOpenMediaDetails = onOpenMediaDetails
                    )
                }
            }
        }
    }
}

@Composable
private fun LibraryWatchedSection(
    watchedMovies: List<ContinueWatchingEntry>,
    watchedLive: List<ContinueWatchingEntry>,
    onResume: (ContinueWatchingEntry) -> Unit,
    onRemove: (String) -> Unit,
    onClearAllHistory: () -> Unit,
    onExploreMovies: () -> Unit
) {
    var showClearAllDialog by remember { mutableStateOf(false) }

    if (showClearAllDialog) {
        AlertDialog(
            onDismissRequest = { showClearAllDialog = false },
            containerColor = NeliSurface,
            titleContentColor = NeliTextPrimary,
            textContentColor = NeliTextSecondary,
            title = {
                Text(
                    text = "Clear All Watch History?",
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 17.sp
                )
            },
            text = {
                Text(
                    text = "This removes all watched movies, series, and live TV entries from your Watch History and Continue Watching shelf.",
                    fontSize = 13.sp,
                    lineHeight = 19.sp
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showClearAllDialog = false
                        onClearAllHistory()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = NeliMagenta),
                    modifier = Modifier.testTag("confirm_clear_all_history_btn")
                ) {
                    Text("Clear All", color = Color.White, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearAllDialog = false }) {
                    Text("Cancel", color = NeliTextSecondary)
                }
            }
        )
    }

    if (watchedMovies.isEmpty() && watchedLive.isEmpty()) {
        LibraryEmptyStateCard(
            icon = Icons.Default.History,
            title = "No Watched Movies Yet",
            subtitle = "Movies and series you start watching on Neliplay will appear here with exact resume timestamps.",
            ctaLabel = "Discover Movies",
            onCtaClick = onExploreMovies,
            testTag = "library_watched_empty"
        )
        return
    }

    val continueWatchingEntries = remember(watchedMovies) {
        watchedMovies
            .filter { it.progressPercent < 95 && it.lastPositionMs > 0L }
            .distinctBy { it.seriesId.ifBlank { it.id } }
    }
    val continueWatchingKeySet = remember(continueWatchingEntries) {
        continueWatchingEntries.map { it.id }.toSet()
    }
    val finishedWatchedMovies = remember(watchedMovies, continueWatchingKeySet) {
        watchedMovies.filterNot { it.id in continueWatchingKeySet }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("library_watched_list"),
        contentPadding = PaddingValues(top = 6.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item(key = "watched_top_bar") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = if (continueWatchingEntries.isNotEmpty()) {
                            "Continue Watching (${continueWatchingEntries.size})"
                        } else if (finishedWatchedMovies.isNotEmpty()) {
                            "Watched History (${finishedWatchedMovies.size})"
                        } else {
                            "Watch History (${watchedLive.size})"
                        },
                        color = NeliTextPrimary,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    if (continueWatchingEntries.isNotEmpty()) {
                        Text(
                            text = "Pick up right where you stopped",
                            color = NeliTextSecondary,
                            fontSize = 11.5.sp
                        )
                    }
                }
                Row(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(50))
                        .background(NeliMagenta.copy(alpha = 0.14f))
                        .border(1.dp, NeliMagenta.copy(alpha = 0.45f), RoundedCornerShape(50))
                        .clickable { showClearAllDialog = true }
                        .padding(horizontal = 12.dp, vertical = 7.dp)
                        .testTag("clear_all_watch_history_btn"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.DeleteSweep,
                        contentDescription = "Clear All Watch History",
                        tint = NeliMagenta,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "Clear All",
                        color = NeliMagenta,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
            }
        }

        if (continueWatchingEntries.isNotEmpty()) {
            item(key = "library_continue_watching_rail_item") {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("library_continue_watching_rail")
                ) {
                    items(continueWatchingEntries, key = { "lib_cw_${it.id}" }) { entry ->
                        LibraryContinueWatchingCard(
                            entry = entry,
                            onResume = { onResume(entry) },
                            onRemove = { onRemove(entry.id) }
                        )
                    }
                }
            }
        }

        if (finishedWatchedMovies.isNotEmpty()) {
            if (continueWatchingEntries.isNotEmpty()) {
                item(key = "watched_history_header") {
                    Text(
                        text = "Watched History (${finishedWatchedMovies.size})",
                        color = NeliTextPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.ExtraBold,
                        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp)
                    )
                }
            }

            items(finishedWatchedMovies, key = { "watched_${it.id}" }) { entry ->
                Box(modifier = Modifier.padding(horizontal = 16.dp)) {
                    WatchedMovieHistoryCard(
                        entry = entry,
                        onResume = { onResume(entry) },
                        onRemove = { onRemove(entry.id) }
                    )
                }
            }
        }

        if (watchedLive.isNotEmpty()) {
            item(key = "watched_live_header") {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Recently Watched Live TV",
                    color = NeliTextPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.ExtraBold,
                    modifier = Modifier.padding(horizontal = 16.dp)
                )
            }

            items(watchedLive, key = { "live_hist_${it.id}" }) { entry ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(NeliSurface)
                        .border(1.dp, NeliBorder, RoundedCornerShape(16.dp))
                        .clickable { onResume(entry) }
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(NeliMagenta.copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.LiveTv,
                            contentDescription = "Live channel",
                            tint = NeliMagenta,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = entry.title,
                            color = NeliTextPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = entry.lastLineLabel.ifBlank { "Live TV • Watched recently" },
                            color = NeliTextSecondary,
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(onClick = { onRemove(entry.id) }) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Remove from history",
                            tint = NeliTextSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LibraryContinueWatchingCard(
    entry: ContinueWatchingEntry,
    onResume: () -> Unit,
    onRemove: () -> Unit
) {
    val remainingMins = ((entry.durationMs - entry.lastPositionMs).coerceAtLeast(0L) / 60_000L).toInt()
    val badgeLabel = when {
        entry.durationMs > 60_000L && remainingMins >= 1 -> "${remainingMins}m left"
        else -> "${entry.progressPercent.coerceIn(1, 99)}%"
    }
    Column(
        modifier = Modifier
            .width(196.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(NeliSurface)
            .border(1.dp, NeliBorder, RoundedCornerShape(16.dp))
            .tvGeminiFocusable(shape = RoundedCornerShape(16.dp), onClick = onResume)
            .clickable(onClick = onResume)
            .testTag("library_continue_watching_card_${entry.id}")
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 10f)
                .background(NeliSurfaceVariant)
        ) {
            NeliCinemaArtworkImage(
                mediaId = entry.id,
                primaryUrl = entry.posterUrl,
                secondaryUrl = "",
                isBackdrop = true,
                contentDescription = entry.title,
                widthPx = 384,
                heightPx = 240,
                modifier = Modifier.fillMaxSize()
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color.Black.copy(alpha = 0.25f),
                                Color.Transparent,
                                Color.Black.copy(alpha = 0.65f)
                            )
                        )
                    )
            )
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(NeliLogoButtonBrush),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.PlayArrow,
                    contentDescription = "Resume ${entry.title}",
                    tint = Color.White,
                    modifier = Modifier.size(22.dp)
                )
            }
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(8.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color.Black.copy(alpha = 0.75f))
                    .padding(horizontal = 7.dp, vertical = 3.dp)
            ) {
                Text(
                    text = badgeLabel,
                    color = NeliNeonCyan,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1
                )
            }
            IconButton(
                onClick = onRemove,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .testTag("library_cw_remove_${entry.id}")
            ) {
                Box(
                    modifier = Modifier
                        .size(26.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.68f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Remove from Continue Watching",
                        tint = Color.White,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }
            LinearProgressIndicator(
                progress = { (entry.progressPercent / 100f).coerceIn(0.04f, 1f) },
                color = NeliMagenta,
                trackColor = Color.White.copy(alpha = 0.28f),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(3.5.dp)
            )
        }
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Text(
                text = entry.title,
                color = NeliTextPrimary,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = entry.lastLineLabel.ifBlank {
                    entry.subtitle.ifBlank { "${entry.genre} • ${entry.progressPercent}% watched" }
                },
                color = NeliTextSecondary,
                fontSize = 10.5.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun WatchedMovieHistoryCard(
    entry: ContinueWatchingEntry,
    onResume: () -> Unit,
    onRemove: () -> Unit
) {
    val context = LocalContext.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(NeliSurface)
            .border(1.dp, NeliBorder, RoundedCornerShape(18.dp))
            .tvGeminiFocusable(shape = RoundedCornerShape(18.dp))
            .clickable(onClick = onResume)
            .padding(10.dp)
            .testTag("watched_card_${entry.id}"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .width(104.dp)
                .height(68.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(NeliSurfaceVariant)
        ) {
            NeliCinemaArtworkImage(
                mediaId = entry.id,
                primaryUrl = entry.posterUrl,
                secondaryUrl = "",
                isBackdrop = true,
                contentDescription = entry.title,
                modifier = Modifier.fillMaxSize()
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.28f)),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(CircleShape)
                        .background(NeliLogoButtonBrush),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.PlayArrow,
                        contentDescription = "Resume",
                        tint = Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Text(
                text = entry.title,
                color = NeliTextPrimary,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = entry.lastLineLabel.ifBlank { "${entry.genre} • ${entry.progressPercent}% watched" },
                color = NeliTextSecondary,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            LinearProgressIndicator(
                progress = { (entry.progressPercent / 100f).coerceIn(0.03f, 1f) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .clip(RoundedCornerShape(50)),
                color = NeliMagenta,
                trackColor = NeliSurfaceVariant
            )
        }

        IconButton(
            onClick = onRemove
        ) {
            Icon(
                imageVector = Icons.Default.Close,
                contentDescription = "Remove from watched history",
                tint = NeliTextSecondary,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
private fun LibraryMyListSection(
    watchlist: List<WatchlistItemEntity>,
    onOpenItem: (WatchlistItemEntity) -> Unit,
    onRemoveItem: (WatchlistItemEntity) -> Unit,
    onExploreMovies: () -> Unit
) {
    if (watchlist.isEmpty()) {
        LibraryEmptyStateCard(
            icon = Icons.Default.Bookmark,
            title = "Your Movie List Is Empty",
            subtitle = "Tap + My List on any movie or series to save it here for quick access anytime.",
            ctaLabel = "Browse Catalog",
            onCtaClick = onExploreMovies,
            testTag = "library_mylist_empty"
        )
        return
    }

    val context = LocalContext.current

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val gridColumns = when {
            maxWidth >= 840.dp -> 4
            maxWidth >= 560.dp -> 3
            else -> 2
        }
        val rows = remember(watchlist, gridColumns) { watchlist.chunked(gridColumns) }

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .testTag("library_mylist_grid"),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            items(rows, key = { row -> row.joinToString("_") { it.id } }) { pair ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    pair.forEach { item ->
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(16.dp))
                            .background(NeliSurface)
                            .border(1.dp, NeliBorder, RoundedCornerShape(16.dp))
                            .tvGeminiFocusable(shape = RoundedCornerShape(16.dp))
                            .clickable { onOpenItem(item) }
                            .testTag("watchlist_grid_card_${item.id}")
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(0.72f)
                                .background(NeliSurfaceVariant)
                        ) {
                            AsyncImage(
                                model = ImageRequest.Builder(context)
                                    .data(item.posterUrl)
                                    .crossfade(true)
                                    .diskCachePolicy(CachePolicy.ENABLED)
                                    .build(),
                                contentDescription = item.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(
                                        Brush.verticalGradient(
                                            colors = listOf(
                                                Color.Black.copy(alpha = 0.25f),
                                                Color.Transparent,
                                                Color.Black.copy(alpha = 0.75f)
                                            )
                                        )
                                    )
                            )
                            if (item.rating.isNotBlank()) {
                                Row(
                                    modifier = Modifier
                                        .align(Alignment.TopStart)
                                        .padding(8.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(Color.Black.copy(alpha = 0.72f))
                                        .padding(horizontal = 6.dp, vertical = 3.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Star,
                                        contentDescription = null,
                                        tint = NeliGold,
                                        modifier = Modifier.size(11.dp)
                                    )
                                    Text(
                                        text = item.rating,
                                        color = Color.White,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(6.dp)
                                    .size(32.dp)
                                    .clip(CircleShape)
                                    .background(Color.Black.copy(alpha = 0.68f))
                                    .clickable { onRemoveItem(item) },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.BookmarkRemove,
                                    contentDescription = "Remove from My List",
                                    tint = NeliMagenta,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                            Text(
                                text = item.type.uppercase(),
                                color = NeliGenreCyan,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.ExtraBold,
                                modifier = Modifier
                                    .align(Alignment.BottomStart)
                                    .padding(8.dp)
                            )
                        }
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = item.title,
                                color = NeliTextPrimary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = listOf(item.genre, item.duration)
                                    .filter { it.isNotBlank() }
                                    .joinToString(" • ")
                                    .ifBlank { "Saved on Neliplay" },
                                color = NeliTextSecondary,
                                fontSize = 11.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
                    repeat(gridColumns - pair.size) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun LibraryMoreSection(
    completedDownloadsCount: Int,
    activeDownloadsCount: Int,
    watchedCount: Int,
    watchlistCount: Int,
    userRatings: List<UserMediaRating>,
    mediaCatalog: List<MediaContent>,
    onOpenDownloads: () -> Unit,
    onOpenMediaDetails: (MediaContent) -> Unit
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("library_more_section"),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Offline & Activity Vault Summary Card
        item(key = "library_storage_summary") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(NeliSurface)
                    .border(1.dp, NeliBorder, RoundedCornerShape(20.dp))
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(NeliGenreCyan.copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Storage,
                            contentDescription = "Library Storage",
                            tint = NeliGenreCyan,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Neliplay Cinema Vault",
                            color = NeliTextPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Text(
                            text = "$completedDownloadsCount ready offline • $activeDownloadsCount downloading",
                            color = NeliTextSecondary,
                            fontSize = 12.sp
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    LibraryVaultStatPill(
                        label = "Offline",
                        value = "$completedDownloadsCount",
                        accent = NeliGenreCyan,
                        modifier = Modifier.weight(1f)
                    )
                    LibraryVaultStatPill(
                        label = "Watched",
                        value = "$watchedCount",
                        accent = NeliMagenta,
                        modifier = Modifier.weight(1f)
                    )
                    LibraryVaultStatPill(
                        label = "Saved",
                        value = "$watchlistCount",
                        accent = NeliGold,
                        modifier = Modifier.weight(1f)
                    )
                }

                Button(
                    onClick = onOpenDownloads,
                    colors = ButtonDefaults.buttonColors(containerColor = NeliSurfaceVariant),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, NeliBorder, RoundedCornerShape(12.dp))
                ) {
                    Icon(
                        imageVector = Icons.Default.DownloadDone,
                        contentDescription = null,
                        tint = NeliGenreCyan,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Manage Offline Downloads",
                        color = NeliTextPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        // My Ratings Section
        item(key = "library_ratings_header") {
            Text(
                text = "Your Movie Ratings (${userRatings.size})",
                color = NeliTextPrimary,
                fontSize = 16.sp,
                fontWeight = FontWeight.ExtraBold
            )
        }

        if (userRatings.isEmpty()) {
            item(key = "library_ratings_empty") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(NeliSurface)
                        .border(1.dp, NeliBorder, RoundedCornerShape(16.dp))
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Star,
                        contentDescription = null,
                        tint = NeliGold,
                        modifier = Modifier.size(22.dp)
                    )
                    Text(
                        text = "Rate movies after watching to keep track of your favorites here.",
                        color = NeliTextSecondary,
                        fontSize = 12.sp,
                        lineHeight = 17.sp
                    )
                }
            }
        } else {
            items(userRatings, key = { "rating_${it.mediaId}" }) { rating ->
                val matchedMedia = remember(rating.mediaId, mediaCatalog) {
                    mediaCatalog.firstOrNull { it.id == rating.mediaId }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(NeliSurface)
                        .border(1.dp, NeliBorder, RoundedCornerShape(14.dp))
                        .clickable(enabled = matchedMedia != null) {
                            matchedMedia?.let(onOpenMediaDetails)
                        }
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Movie,
                            contentDescription = null,
                            tint = NeliMagenta,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = rating.title.ifBlank { "Rated Movie" },
                            color = NeliTextPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        repeat(5) { idx ->
                            Icon(
                                imageVector = Icons.Default.Star,
                                contentDescription = null,
                                tint = if (idx < rating.stars) NeliGold else NeliBorder,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LibraryVaultStatPill(
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(NeliSurfaceVariant)
            .border(1.dp, NeliBorder, RoundedCornerShape(14.dp))
            .padding(vertical = 10.dp, horizontal = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(
            text = value,
            color = accent,
            fontSize = 18.sp,
            fontWeight = FontWeight.Black
        )
        Text(
            text = label,
            color = NeliTextSecondary,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
private fun LibraryEmptyStateCard(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    ctaLabel: String,
    onCtaClick: () -> Unit,
    testTag: String
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp)
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(NeliSurface)
                .border(1.dp, NeliBorder, RoundedCornerShape(24.dp))
                .padding(horizontal = 24.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(58.dp)
                    .clip(CircleShape)
                    .background(NeliLogoGradientBrush.let { NeliSurfaceVariant })
                    .border(1.5.dp, NeliLogoGradientBrush, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = title,
                    tint = NeliMagenta,
                    modifier = Modifier.size(28.dp)
                )
            }
            Text(
                text = title,
                color = NeliTextPrimary,
                fontSize = 17.sp,
                fontWeight = FontWeight.ExtraBold,
                textAlign = TextAlign.Center
            )
            Text(
                text = subtitle,
                color = NeliTextSecondary,
                fontSize = 13.sp,
                lineHeight = 19.sp,
                textAlign = TextAlign.Center
            )
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(NeliLogoButtonBrush)
                    .clickable(onClick = onCtaClick)
                    .padding(horizontal = 22.dp, vertical = 11.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Explore,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = ctaLabel,
                        color = Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
            }
        }
    }
}
