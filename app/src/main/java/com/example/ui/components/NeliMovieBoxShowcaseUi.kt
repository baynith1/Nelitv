package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import com.example.model.MediaContent
import com.example.ui.theme.NeliBorder
import com.example.ui.theme.NeliGold
import com.example.ui.theme.NeliLogoButtonBrush
import com.example.ui.theme.NeliMagenta
import com.example.ui.theme.NeliSurface
import com.example.ui.theme.NeliTextPrimary
import com.example.ui.theme.NeliTextSecondary
import com.example.ui.theme.NeliThemeManager
import com.example.ui.theme.NeliWarmOrange

private val MatrixGenres = listOf(
    "All", "Action", "Comedy", "Drama", "Romance",
    "Thriller", "Horror", "Sci-Fi", "Animation", "Crime", "Adventure", "Fantasy"
)

private val MatrixRegions = listOf(
    "All", "Swahili", "America", "Korea", "China", "Africa", "Europe"
)

private val MatrixYears = listOf(
    "All", "2026", "2025", "2024", "2023", "2022", "2021", "2020"
)

private val MatrixSorts = listOf(
    "For you", "Latest", "Rating"
)

/**
 * MovieBox-inspired collapsible 4-row inline filter matrix (Genre, Region, Year, Sort)
 * for Mobile Movie & Series tabs. When any filter or sort differs from defaults, displays
 * a crisp 3-column borderless poster grid with bottom-right ratings directly below.
 */
@Composable
fun NeliMovieBoxMultiFilterMatrix(
    tabTitle: String,
    items: List<MediaContent>,
    onMediaSelected: (MediaContent) -> Unit,
    modifier: Modifier = Modifier
) {
    val isLight = NeliThemeManager.isLightMode
    var isExpanded by rememberSaveable(tabTitle) { mutableStateOf(true) }
    var selectedGenre by rememberSaveable(tabTitle) { mutableStateOf("All") }
    var selectedRegion by rememberSaveable(tabTitle) { mutableStateOf("All") }
    var selectedYear by rememberSaveable(tabTitle) { mutableStateOf("All") }
    var selectedSort by rememberSaveable(tabTitle) { mutableStateOf("For you") }

    val hasActiveFilter = selectedGenre != "All" ||
        selectedRegion != "All" ||
        selectedYear != "All" ||
        selectedSort != "For you"

    val filteredItems = remember(items, selectedGenre, selectedRegion, selectedYear, selectedSort) {
        if (!hasActiveFilter) {
            emptyList()
        } else {
            val matched = items.filter { item ->
                matchesGenre(item, selectedGenre) &&
                    matchesRegion(item, selectedRegion) &&
                    matchesYear(item, selectedYear)
            }
            when (selectedSort) {
                "Latest" -> matched.sortedWith(
                    compareByDescending<MediaContent> { parseYearInt(it.releaseYear) }
                        .thenByDescending { it.updatedAtMs.coerceAtLeast(it.createdAtEpochMs) }
                )
                "Rating" -> matched.sortedWith(
                    compareByDescending<MediaContent> { parseRatingFloat(it.rating) }
                        .thenByDescending { it.viewsCount }
                )
                else -> matched
            }
        }
    }

    val containerBg = if (isLight) NeliSurface else Color(0xFF13161E)
    val containerBorder = if (isLight) NeliBorder else Color.White.copy(alpha = 0.08f)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp)
            .testTag("mb_mobile_filter_matrix_$tabTitle"),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(containerBg)
                .border(1.dp, containerBorder, RoundedCornerShape(16.dp))
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Tune,
                        contentDescription = "Filter options",
                        tint = NeliWarmOrange,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = if (tabTitle.equals("Movie", ignoreCase = true)) {
                            "Filter Movies"
                        } else {
                            "Filter Series"
                        },
                        color = NeliTextPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold
                    )
                    if (hasActiveFilter) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(NeliMagenta.copy(alpha = 0.18f))
                                .padding(horizontal = 8.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = "${filteredItems.size} found",
                                color = NeliMagenta,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (hasActiveFilter) {
                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(999.dp))
                                .clickable {
                                    selectedGenre = "All"
                                    selectedRegion = "All"
                                    selectedYear = "All"
                                    selectedSort = "For you"
                                }
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                                .testTag("mb_filter_reset_btn"),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "Reset",
                                color = NeliWarmOrange,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }

                    Row(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(999.dp))
                            .clickable { isExpanded = !isExpanded }
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                            .testTag("mb_filter_toggle_btn"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = if (isExpanded) "Collapse" else "Filters",
                            color = NeliTextSecondary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium
                        )
                        Icon(
                            imageVector = if (isExpanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                            contentDescription = if (isExpanded) "Collapse filters" else "Expand filters",
                            tint = NeliTextSecondary,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }

            AnimatedVisibility(
                visible = isExpanded,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut()
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    FilterChipRow(
                        options = MatrixGenres,
                        selected = selectedGenre,
                        rowKey = "genre",
                        onSelect = { selectedGenre = it }
                    )
                    FilterChipRow(
                        options = MatrixRegions,
                        selected = selectedRegion,
                        rowKey = "region",
                        onSelect = { selectedRegion = it }
                    )
                    FilterChipRow(
                        options = MatrixYears,
                        selected = selectedYear,
                        rowKey = "year",
                        onSelect = { selectedYear = it }
                    )
                    FilterChipRow(
                        options = MatrixSorts,
                        selected = selectedSort,
                        rowKey = "sort",
                        onSelect = { selectedSort = it }
                    )
                }
            }
        }

        if (hasActiveFilter) {
            if (filteredItems.isEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(containerBg)
                        .border(1.dp, containerBorder, RoundedCornerShape(16.dp))
                        .padding(horizontal = 16.dp, vertical = 22.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "No matching titles for these filters",
                        color = NeliTextPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "Try switching year, region, or genre to explore more.",
                        color = NeliTextSecondary,
                        fontSize = 12.sp
                    )
                    Row(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(999.dp))
                            .background(NeliLogoButtonBrush)
                            .clickable {
                                selectedGenre = "All"
                                selectedRegion = "All"
                                selectedYear = "All"
                                selectedSort = "For you"
                            }
                            .padding(horizontal = 16.dp, vertical = 8.dp)
                            .testTag("mb_filter_empty_reset_btn"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = "Reset filters",
                            tint = Color.White,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = "Reset Filters",
                            color = Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            } else {
                val previewRows = remember(filteredItems) {
                    filteredItems.take(18).chunked(3)
                }
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    previewRows.forEach { rowItems ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            rowItems.forEach { media ->
                                Box(modifier = Modifier.weight(1f)) {
                                    MatrixGridPosterTile(
                                        media = media,
                                        onClick = { onMediaSelected(media) }
                                    )
                                }
                            }
                            repeat((3 - rowItems.size).coerceAtLeast(0)) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FilterChipRow(
    options: List<String>,
    selected: String,
    rowKey: String,
    onSelect: (String) -> Unit
) {
    val isLight = NeliThemeManager.isLightMode
    LazyRow(
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        contentPadding = PaddingValues(vertical = 1.dp)
    ) {
        items(options, key = { "${rowKey}_$it" }) { option ->
            val isSelected = option == selected
            val pillBg = when {
                isSelected -> NeliMagenta.copy(alpha = if (isLight) 0.14f else 0.22f)
                else -> Color.Transparent
            }
            val pillBorder = if (isSelected) {
                NeliWarmOrange.copy(alpha = 0.65f)
            } else {
                Color.Transparent
            }
            val textColor = when {
                isSelected -> if (isLight) NeliMagenta else Color(0xFFFF8BC0)
                else -> NeliTextSecondary
            }

            Box(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(8.dp))
                    .background(pillBg)
                    .border(
                        width = if (isSelected) 1.dp else 0.dp,
                        color = pillBorder,
                        shape = RoundedCornerShape(8.dp)
                    )
                    .clickable { onSelect(option) }
                    .padding(horizontal = 10.dp, vertical = 6.dp)
                    .testTag("mb_chip_${rowKey}_${option.lowercase().replace(" ", "_")}"),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = option,
                    color = textColor,
                    fontSize = 12.sp,
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun MatrixGridPosterTile(
    media: MediaContent,
    onClick: () -> Unit
) {
    val context = LocalContext.current
    val ratingText = remember(media.rating) {
        val parsed = parseRatingFloat(media.rating)
        if (parsed > 0f) String.format(java.util.Locale.US, "%.1f", parsed) else ""
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag("mb_filtered_poster_${media.id}"),
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .clip(RoundedCornerShape(10.dp))
                .background(Color(0xFF191D28))
        ) {
            AsyncImage(
                model = ImageRequest.Builder(context)
                    .data(media.posterUrl.ifBlank { media.backdropUrl })
                    .crossfade(true)
                    .diskCachePolicy(CachePolicy.ENABLED)
                    .memoryCachePolicy(CachePolicy.ENABLED)
                    .build(),
                contentDescription = media.cleanDisplayTitle,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(34.dp)
                    .align(Alignment.BottomCenter)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.78f))
                        )
                    )
            )
            if (ratingText.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(6.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color.Black.copy(alpha = 0.72f))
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
                        text = ratingText,
                        color = NeliGold,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
        Text(
            text = media.cleanDisplayTitle,
            color = NeliTextPrimary,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            lineHeight = 15.sp
        )
    }
}

private data class SpotlightCardSpec(
    val id: String,
    val title: String,
    val subtitle: String,
    val items: List<MediaContent>,
    val gradientColors: List<Color>,
    val accentTint: Color
)

/**
 * MovieBox-inspired swipeable atmospheric spotlight deck on Mobile Home:
 * curated tinted cards ("Top Movies This Week", "Trending Series & Drama",
 * and "Swahili Narrated Hits" / "Action Spotlight") with 3 ranked titles and
 * quick Play pill buttons.
 */
@Composable
fun NeliMovieBoxTopPickSpotlightDeck(
    topMovies: List<MediaContent>,
    trendingSeries: List<MediaContent>,
    thirdCollection: List<MediaContent>,
    thirdCardTitle: String,
    onMediaSelected: (MediaContent) -> Unit,
    onPlayMedia: (MediaContent) -> Unit,
    modifier: Modifier = Modifier
) {
    val cards = remember(topMovies, trendingSeries, thirdCollection, thirdCardTitle) {
        buildList {
            if (topMovies.isNotEmpty()) {
                add(
                    SpotlightCardSpec(
                        id = "top_movies_week",
                        title = "Top Movies This Week",
                        subtitle = "Most watched on NeliPlay",
                        items = topMovies.take(3),
                        gradientColors = listOf(Color(0xFF6B1A52), Color(0xFF28122E), Color(0xFF13131E)),
                        accentTint = NeliMagenta
                    )
                )
            }
            if (trendingSeries.isNotEmpty()) {
                add(
                    SpotlightCardSpec(
                        id = "trending_series_drama",
                        title = "Trending Series & Drama",
                        subtitle = "Binge-worthy episodes",
                        items = trendingSeries.take(3),
                        gradientColors = listOf(Color(0xFF1A4B42), Color(0xFF142B2A), Color(0xFF11161C)),
                        accentTint = Color(0xFF34D399)
                    )
                )
            }
            if (thirdCollection.isNotEmpty()) {
                add(
                    SpotlightCardSpec(
                        id = "curated_spotlight_third",
                        title = thirdCardTitle,
                        subtitle = "Handpicked for you",
                        items = thirdCollection.take(3),
                        gradientColors = listOf(Color(0xFF6A3117), Color(0xFF2E1A14), Color(0xFF151318)),
                        accentTint = NeliWarmOrange
                    )
                )
            }
        }
    }

    if (cards.isEmpty()) return

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("mb_spotlight_deck"),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        LazyRow(
            contentPadding = PaddingValues(horizontal = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            items(cards, key = { it.id }) { card ->
                SpotlightAtmosphericCard(
                    spec = card,
                    onMediaSelected = onMediaSelected,
                    onPlayMedia = onPlayMedia
                )
            }
        }
    }
}

@Composable
private fun SpotlightAtmosphericCard(
    spec: SpotlightCardSpec,
    onMediaSelected: (MediaContent) -> Unit,
    onPlayMedia: (MediaContent) -> Unit
) {
    val context = LocalContext.current
    val leadBackdrop = spec.items.firstOrNull()?.let { it.backdropUrl.ifBlank { it.posterUrl } }.orEmpty()

    Box(
        modifier = Modifier
            .width(306.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(Brush.verticalGradient(spec.gradientColors))
            .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(20.dp))
            .testTag("mb_spotlight_card_${spec.id}")
    ) {
        if (leadBackdrop.isNotBlank()) {
            AsyncImage(
                model = ImageRequest.Builder(context)
                    .data(leadBackdrop)
                    .crossfade(true)
                    .diskCachePolicy(CachePolicy.ENABLED)
                    .memoryCachePolicy(CachePolicy.ENABLED)
                    .build(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                alpha = 0.24f,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(118.dp)
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(118.dp)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                spec.gradientColors.first().copy(alpha = 0.35f),
                                spec.gradientColors[1].copy(alpha = 0.92f)
                            )
                        )
                    )
            )
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = spec.title,
                    color = Color.White,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = spec.subtitle,
                    color = Color.White.copy(alpha = 0.72f),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium
                )
            }

            spec.items.forEachIndexed { index, item ->
                SpotlightRankedItemRow(
                    rank = index + 1,
                    media = item,
                    accentTint = spec.accentTint,
                    onOpenDetails = { onMediaSelected(item) },
                    onQuickPlay = { onPlayMedia(item) }
                )
            }
        }
    }
}

@Composable
private fun SpotlightRankedItemRow(
    rank: Int,
    media: MediaContent,
    accentTint: Color,
    onOpenDetails: () -> Unit,
    onQuickPlay: () -> Unit
) {
    val context = LocalContext.current
    val metaLine = remember(media.releaseYear, media.primaryGenre, media.rating) {
        buildList {
            val yr = media.releaseYear.filter { it.isDigit() }.take(4)
            if (yr.isNotBlank()) add(yr)
            val genreLabel = media.primaryGenre.ifBlank { media.genre }.trim()
            if (genreLabel.isNotBlank()) add(genreLabel)
            val r = parseRatingFloat(media.rating)
            if (r > 0f) add("★ ${String.format(java.util.Locale.US, "%.1f", r)}")
        }.joinToString(" • ")
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(Color.Black.copy(alpha = 0.24f))
            .clickable(onClick = onOpenDetails)
            .padding(horizontal = 8.dp, vertical = 7.dp)
            .testTag("mb_spotlight_row_${media.id}"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .width(46.dp)
                .height(62.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(Color(0xFF1A1D28))
        ) {
            AsyncImage(
                model = ImageRequest.Builder(context)
                    .data(media.posterUrl.ifBlank { media.backdropUrl })
                    .crossfade(true)
                    .diskCachePolicy(CachePolicy.ENABLED)
                    .memoryCachePolicy(CachePolicy.ENABLED)
                    .build(),
                contentDescription = media.cleanDisplayTitle,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(3.dp)
                    .size(16.dp)
                    .clip(CircleShape)
                    .background(accentTint.copy(alpha = 0.92f)),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = rank.toString(),
                    color = Color.White,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.ExtraBold
                )
            }
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Text(
                text = media.cleanDisplayTitle,
                color = Color.White,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (metaLine.isNotBlank()) {
                Text(
                    text = metaLine,
                    color = Color.White.copy(alpha = 0.72f),
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        Row(
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .clip(RoundedCornerShape(999.dp))
                .background(Color.White.copy(alpha = 0.16f))
                .border(1.dp, Color.White.copy(alpha = 0.22f), RoundedCornerShape(999.dp))
                .clickable(onClick = onQuickPlay)
                .padding(horizontal = 10.dp, vertical = 6.dp)
                .testTag("mb_spotlight_play_${media.id}"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Icon(
                imageVector = Icons.Default.PlayArrow,
                contentDescription = "Play ${media.cleanDisplayTitle}",
                tint = Color.White,
                modifier = Modifier.size(14.dp)
            )
            Text(
                text = "Play",
                color = Color.White,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

private fun matchesGenre(item: MediaContent, selectedGenre: String): Boolean {
    if (selectedGenre == "All") return true
    val needle = selectedGenre.lowercase()
    val hay = buildString {
        append(item.genre).append(' ')
        append(item.primaryGenre).append(' ')
        append(item.subGenres.joinToString(" "))
    }.lowercase()
    return when (needle) {
        "sci-fi" -> hay.contains("sci-fi") || hay.contains("science fiction") || hay.contains("scifi")
        else -> hay.contains(needle)
    }
}

private fun matchesRegion(item: MediaContent, selectedRegion: String): Boolean {
    if (selectedRegion == "All") return true
    val hay = buildString {
        append(item.originalLanguage).append(' ')
        append(item.narrationLanguage).append(' ')
        append(item.production).append(' ')
        append(item.productionCountries.joinToString(" ")).append(' ')
        append(item.genre).append(' ')
        append(item.subGenres.joinToString(" "))
    }.lowercase()
    return when (selectedRegion) {
        "Swahili" -> item.hasSwahiliBadge || hay.contains("swahili") || hay.contains("tanzania") || hay.contains("bongo")
        "America" -> hay.contains("united states") || hay.contains("usa") || hay.contains("american") ||
            hay.contains("hollywood") || item.originalLanguage.equals("en", ignoreCase = true)
        "Korea" -> hay.contains("korea") || hay.contains("k-drama") || item.originalLanguage.equals("ko", ignoreCase = true)
        "China" -> hay.contains("china") || hay.contains("chinese") || hay.contains("hong kong") ||
            hay.contains("taiwan") || hay.contains("c-drama") || item.originalLanguage.equals("zh", ignoreCase = true)
        "Africa" -> item.hasSwahiliBadge || hay.contains("africa") || hay.contains("nigeria") ||
            hay.contains("nollywood") || hay.contains("kenya") || hay.contains("tanzania") || hay.contains("south africa")
        "Europe" -> hay.contains("united kingdom") || hay.contains("france") || hay.contains("spain") ||
            hay.contains("italy") || hay.contains("germany") || hay.contains("europe") ||
            item.originalLanguage.lowercase() in setOf("fr", "es", "de", "it")
        else -> true
    }
}

private fun matchesYear(item: MediaContent, selectedYear: String): Boolean {
    if (selectedYear == "All") return true
    val yr = item.releaseYear.filter { it.isDigit() }.take(4)
    return yr == selectedYear
}

private fun parseYearInt(raw: String): Int {
    return raw.filter { it.isDigit() }.take(4).toIntOrNull() ?: 0
}

private fun parseRatingFloat(raw: String): Float {
    val clean = raw.replace(",", ".").trim()
    val match = Regex("""\d+(\.\d+)?""").find(clean)?.value ?: return 0f
    return match.toFloatOrNull() ?: 0f
}
