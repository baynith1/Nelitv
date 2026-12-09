package com.example.ui.screens

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.CachePolicy
import coil.request.ImageRequest
import com.example.data.HongniuApiService
import com.example.data.MediaContentRepository
import com.example.model.MediaContent
import com.example.ui.theme.NeliBackground
import com.example.ui.theme.NeliBorder
import com.example.ui.theme.NeliGenreCyan
import com.example.ui.theme.NeliGold
import com.example.ui.theme.NeliLogoButtonBrush
import com.example.ui.theme.NeliMagenta
import com.example.ui.theme.NeliSurface
import com.example.ui.theme.NeliSurfaceVariant
import com.example.ui.theme.NeliTextPrimary
import com.example.ui.theme.NeliTextSecondary
import com.example.ui.tv.tvGeminiFocusable
import kotlinx.coroutines.launch

/**
 * Dedicated Specific Genre / Category Page ("Action", "Drama", "Swahili", "Binge-Worthy Series", etc.)
 * Opened whenever the user taps "More", "See All", a Genre card in Discovery, or a genre pill in Movie Details.
 */
@Composable
fun NeliplayGenreScreen(
    genreTitle: String,
    mediaCatalog: List<MediaContent>,
    isTvDevice: Boolean = false,
    onBack: () -> Unit,
    onMediaSelected: (MediaContent) -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)

    var activeSort by rememberSaveable(genreTitle) { mutableStateOf("All") }
    val sortChips = remember { listOf("All", "Top Rated", "Newest", "Movies", "Series") }
    val coroutineScope = rememberCoroutineScope()

    val resolvedHongniuTypeId = remember(genreTitle) {
        val key = genreTitle.trim().lowercase()
        val liveCats = HongniuApiService.categories.value
        liveCats.firstOrNull {
            it.normalizedName.equals(genreTitle, true) || it.providerName.equals(genreTitle, true)
        }?.typeId ?: when {
            key == "action" -> 5
            key == "comedy" -> 6
            key == "romance" -> 7
            key == "sci-fi" || key == "scifi" -> 8
            key == "horror" -> 9
            key == "drama" -> 10
            key == "war" -> 11
            key.contains("documentary") -> 19
            key.contains("anime") -> 37
            key.contains("short drama") -> 30
            key.contains("series") -> 2
            key == "movies" -> 1
            else -> null
        }
    }

    var currentPage by rememberSaveable(genreTitle) { mutableIntStateOf(1) }
    var isLoadingMore by remember { mutableStateOf(false) }
    var hasMoreRemotePages by rememberSaveable(genreTitle) { mutableStateOf(true) }
    var remoteTotalCount by rememberSaveable(genreTitle) { mutableIntStateOf(0) }
    var remoteError by remember { mutableStateOf<String?>(null) }

    val supportsRemotePagination = remember(genreTitle) {
        !genreTitle.contains("Swahili", ignoreCase = true)
    }

    // Fetch first page for this category or full catalog lazily when opened
    LaunchedEffect(genreTitle, resolvedHongniuTypeId) {
        if (supportsRemotePagination) {
            isLoadingMore = true
            val res = MediaContentRepository.loadHongniuCategoryPage(resolvedHongniuTypeId, page = 1, pageSize = 60)
            isLoadingMore = false
            hasMoreRemotePages = res.hasMorePages
            if (res.totalRecords > 0) remoteTotalCount = res.totalRecords
            remoteError = res.errorMessage.takeIf { it.isNotBlank() }
        } else {
            hasMoreRemotePages = false
        }
    }

    val baseGenreItems = remember(genreTitle, mediaCatalog, resolvedHongniuTypeId) {
        val safe = mediaCatalog.filter { !it.isAdult && it.published }
        val key = genreTitle.trim()
        when {
            key.equals("All", true) ||
                key.equals("Popular", true) ||
                key.equals("Top 10 on Neliplay", true) ||
                key.equals("Trending", true) -> {
                safe.sortedByDescending { it.rating.toDoubleOrNull() ?: 0.0 }
            }
            key.contains("Swahili", ignoreCase = true) -> {
                safe.filter {
                    it.narrated || it.narrationLanguage.contains("swahili", true) ||
                        it.originalLanguage.equals("sw", true) ||
                        it.subGenres.any { g -> g.contains("swahili", true) }
                }
            }
            key.contains("Anime", ignoreCase = true) -> {
                safe.filter { it.isAnime }
            }
            key.contains("Short Drama", ignoreCase = true) -> {
                safe.filter { it.isShortDrama }
            }
            key.contains("Documentary", ignoreCase = true) -> {
                safe.filter { it.isDocumentary }
            }
            key.equals("Series", true) || key.contains("Series", ignoreCase = true) -> {
                safe.filter { it.isSeries }
            }
            key.equals("Movies", true) || key.equals("New & Popular Movies", true) -> {
                safe.filter { it.isMovie }
            }
            else -> {
                safe.filter { m ->
                    (resolvedHongniuTypeId != null && m.providerCategoryId == resolvedHongniuTypeId) ||
                        m.primaryGenre.equals(key, true) ||
                        m.genre.contains(key, true) ||
                        m.subGenres.any { it.equals(key, true) || it.contains(key, true) }
                }
            }
        }
    }

    val displayedItems = remember(baseGenreItems, activeSort) {
        when (activeSort) {
            "Top Rated" -> baseGenreItems.sortedByDescending { it.rating.toDoubleOrNull() ?: 0.0 }
            "Newest" -> baseGenreItems.sortedByDescending { it.releaseYear.toIntOrNull() ?: 0 }
            "Movies" -> baseGenreItems.filter { it.isMovie }
            "Series" -> baseGenreItems.filter { it.isSeries }
            else -> baseGenreItems
        }
    }

    val cutoutTop = WindowInsets.displayCutout.asPaddingValues().calculateTopPadding()
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val safeTop = if (isTvDevice) 12.dp else maxOf(cutoutTop, statusTop, 20.dp) + 8.dp

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(NeliBackground)
            .windowInsetsPadding(WindowInsets.navigationBars)
            .testTag("neliplay_genre_screen")
    ) {
        // Subtle ambient header with transparent glass back button
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            NeliMagenta.copy(alpha = 0.16f),
                            Color.Transparent
                        )
                    )
                )
                .padding(top = safeTop, start = 16.dp, end = 16.dp, bottom = 12.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.08f))
                            .border(1.dp, Color.White.copy(alpha = 0.18f), CircleShape)
                            .tvGeminiFocusable(shape = CircleShape, onClick = onBack)
                            .testTag("genre_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                            tint = NeliTextPrimary
                        )
                    }

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = genreTitle,
                            color = NeliTextPrimary,
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Black,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = if (remoteTotalCount > displayedItems.size) {
                                "${displayedItems.size} loaded • ${"%,d".format(remoteTotalCount)} total in category"
                            } else {
                                "${displayedItems.size} title${if (displayedItems.size == 1) "" else "s"} available on Neliplay"
                            },
                            color = NeliTextSecondary,
                            fontSize = 12.sp
                        )
                    }
                }

                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    items(sortChips, key = { "genre_sort_$it" }) { chip ->
                        val selected = activeSort == chip
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .then(
                                    if (selected) Modifier.background(NeliLogoButtonBrush)
                                    else Modifier
                                        .background(Color.White.copy(alpha = 0.06f))
                                        .border(1.dp, NeliBorder, RoundedCornerShape(50))
                                )
                                .tvGeminiFocusable(shape = RoundedCornerShape(50), onClick = { activeSort = chip })
                                .clickable { activeSort = chip }
                                .padding(horizontal = 14.dp, vertical = 7.dp)
                        ) {
                            Text(
                                text = chip,
                                color = if (selected) Color.White else NeliTextPrimary,
                                fontSize = 12.sp,
                                fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.SemiBold
                            )
                        }
                    }
                }
            }
        }

        if (displayedItems.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(32.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Movie,
                        contentDescription = null,
                        tint = NeliMagenta,
                        modifier = Modifier.size(44.dp)
                    )
                    Text(
                        text = "No titles in \"$genreTitle\" yet",
                        color = NeliTextPrimary,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Pull down or tap refresh to explore more titles in this category.",
                        color = NeliTextSecondary,
                        fontSize = 12.5.sp
                    )
                }
            }
        } else {
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val columns = when {
                    isTvDevice || maxWidth >= 840.dp -> 5
                    maxWidth >= 600.dp -> 4
                    maxWidth < 350.dp -> 2
                    else -> 3
                }
                val rows = remember(displayedItems, columns) {
                    displayedItems.chunked(columns)
                }

                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("genre_poster_grid"),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 40.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    items(rows, key = { r -> r.joinToString("_") { it.id } }) { rowItems ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            rowItems.forEach { media ->
                                GenreGridPosterCard(
                                    media = media,
                                    onClick = { onMediaSelected(media) },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            repeat(columns - rowItems.size) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }

                    // Paginated Lazy Loading footer (loads next page from Hongniu without dumping full catalog)
                    if (hasMoreRemotePages || isLoadingMore) {
                        item(key = "genre_pagination_footer") {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 10.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                if (isLoadingMore) {
                                    CircularProgressIndicator(
                                        color = NeliMagenta,
                                        strokeWidth = 2.5.dp,
                                        modifier = Modifier.size(28.dp)
                                    )
                                } else {
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(22.dp))
                                            .background(Color.White.copy(alpha = 0.08f))
                                            .border(1.dp, NeliGenreCyan.copy(alpha = 0.55f), RoundedCornerShape(22.dp))
                                            .tvGeminiFocusable(shape = RoundedCornerShape(22.dp)) {
                                                coroutineScope.launch {
                                                    isLoadingMore = true
                                                    val next = currentPage + 1
                                                    val res = MediaContentRepository.loadHongniuCategoryPage(
                                                        typeId = resolvedHongniuTypeId,
                                                        page = next,
                                                        pageSize = 60
                                                    )
                                                    isLoadingMore = false
                                                    if (res.items.isNotEmpty()) currentPage = next
                                                    if (res.totalRecords > 0) remoteTotalCount = res.totalRecords
                                                    hasMoreRemotePages = res.hasMorePages
                                                    remoteError = res.errorMessage.takeIf { it.isNotBlank() }
                                                }
                                            }
                                            .clickable {
                                                coroutineScope.launch {
                                                    isLoadingMore = true
                                                    val next = currentPage + 1
                                                    val res = MediaContentRepository.loadHongniuCategoryPage(
                                                        typeId = resolvedHongniuTypeId,
                                                        page = next,
                                                        pageSize = 60
                                                    )
                                                    isLoadingMore = false
                                                    if (res.items.isNotEmpty()) currentPage = next
                                                    if (res.totalRecords > 0) remoteTotalCount = res.totalRecords
                                                    hasMoreRemotePages = res.hasMorePages
                                                    remoteError = res.errorMessage.takeIf { it.isNotBlank() }
                                                }
                                            }
                                            .padding(horizontal = 24.dp, vertical = 11.dp)
                                            .testTag("genre_load_more_button")
                                    ) {
                                        Text(
                                            text = "Load More (Page ${currentPage + 1})",
                                            color = Color.White,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (!remoteError.isNullOrBlank()) {
                        item(key = "genre_remote_error") {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 6.dp, vertical = 4.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Couldn't load more titles right now.",
                                    color = Color(0xFFFCA5A5),
                                    fontSize = 12.sp
                                )
                                Text(
                                    text = "Retry",
                                    color = NeliMagenta,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier
                                        .clickable {
                                            coroutineScope.launch {
                                                isLoadingMore = true
                                                remoteError = null
                                                val res = MediaContentRepository.loadHongniuCategoryPage(
                                                    typeId = resolvedHongniuTypeId,
                                                    page = currentPage + 1,
                                                    pageSize = 60
                                                )
                                                isLoadingMore = false
                                                if (res.items.isNotEmpty()) currentPage += 1
                                                hasMoreRemotePages = res.hasMorePages
                                                remoteError = res.errorMessage.takeIf { it.isNotBlank() }
                                            }
                                        }
                                        .padding(horizontal = 8.dp, vertical = 4.dp)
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
private fun GenreGridPosterCard(
    media: MediaContent,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    Column(
        modifier = modifier
            .tvGeminiFocusable(shape = RoundedCornerShape(14.dp), onClick = onClick)
            .clickable(onClick = onClick)
            .testTag("genre_card_${media.id}"),
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(0.68f)
                .clip(RoundedCornerShape(14.dp))
                .background(NeliSurfaceVariant)
                .border(1.dp, NeliBorder.copy(alpha = 0.6f), RoundedCornerShape(14.dp))
        ) {
            AsyncImage(
                model = ImageRequest.Builder(context)
                    .data(media.posterUrl.ifBlank { media.backdropUrl })
                    .crossfade(true)
                    .diskCachePolicy(CachePolicy.ENABLED)
                    .build(),
                contentDescription = media.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color.Transparent,
                                Color.Transparent,
                                Color.Black.copy(alpha = 0.72f)
                            )
                        )
                    )
            )

            if (media.rating.isNotBlank()) {
                Row(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color.Black.copy(alpha = 0.62f))
                        .padding(horizontal = 5.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Star,
                        contentDescription = null,
                        tint = NeliGold,
                        modifier = Modifier.size(10.dp)
                    )
                    Text(
                        text = media.rating,
                        color = Color.White,
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            if (media.isSeries || media.narrated) {
                Text(
                    text = if (media.isSeries) "SERIES" else "SWAHILI",
                    color = if (media.isSeries) NeliGenreCyan else NeliGold,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Black,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(horizontal = 7.dp, vertical = 5.dp)
                )
            }
        }

        Text(
            text = media.title,
            color = NeliTextPrimary,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = listOfNotNull(
                media.releaseYear.takeIf { it.isNotBlank() },
                media.primaryGenre.takeIf { it.isNotBlank() }
            ).joinToString(" • "),
            color = NeliTextSecondary,
            fontSize = 10.5.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
