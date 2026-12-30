package com.example.ui.screens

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
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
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
import com.example.R
import com.example.data.HongniuApiService
import com.example.data.MediaContentRepository
import com.example.data.UserLocationManager
import com.example.model.MediaContent
import com.example.ui.theme.NeliBackground
import com.example.ui.theme.NeliGold
import com.example.ui.theme.NeliLogoButtonBrush
import com.example.ui.theme.NeliMagenta
import com.example.ui.theme.NeliNeonCyan
import com.example.ui.theme.NeliTextPrimary
import com.example.ui.theme.NeliTextSecondary
import com.example.ui.theme.NeliThemeManager
import com.example.ui.theme.NeliWarmOrange
import com.example.ui.tv.tvGeminiFocusable

/**
 * MovieBox-Style Split-Sidebar Ranking & Category Explorer Screen in NeliPlay Brand Colors:
 * - Left vertical category rail (`Popular`, `TOP100`, `Movies`, `Series`, `Anime`, `Short Drama`,
 *   `Action`, `Horror`, `Romance`, `Comedy`, `Sci-Fi`, `Drama`, `Swahili` in TZ/KE) with vertical NeliMagenta active indicator.
 * - Right ranked scrollable list with `TOP 01` / `TOP 02` / `TOP 03` / `04+` badges, gold star ratings,
 *   and sleek NeliPlay brand-colored Watch CTA pills.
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

    val context = LocalContext.current
    val regionInfo by UserLocationManager.regionInfo.collectAsState()
    val isFamilyMode = NeliThemeManager.isFamilyModeEnabled

    val initialCategory = remember(genreTitle) {
        when {
            genreTitle.equals("All", true) || genreTitle.equals("Trending", true) -> "Popular"
            else -> genreTitle.trim().ifBlank { "Popular" }
        }
    }
    var selectedCategory by rememberSaveable(genreTitle) { mutableStateOf(initialCategory) }

    val sidebarCategories = remember(initialCategory, regionInfo.isSwahiliRegion) {
        buildList {
            add("Popular")
            add("TOP100")
            add("Movies")
            add("Series")
            add("Anime")
            add("Short Drama")
            add("Action")
            add("Sci-Fi")
            add("Horror")
            add("Romance")
            add("Comedy")
            add("Drama")
            if (regionInfo.isSwahiliRegion) add("Swahili")
            if (none { it.equals(initialCategory, true) }) {
                add(0, initialCategory)
            }
        }
    }

    val resolvedHongniuTypeId = remember(selectedCategory) {
        val key = selectedCategory.trim().lowercase()
        val liveCats = HongniuApiService.categories.value
        liveCats.firstOrNull {
            it.normalizedName.equals(selectedCategory, true) || it.providerName.equals(selectedCategory, true)
        }?.typeId ?: when {
            key == "action" -> 5
            key == "comedy" -> 6
            key == "romance" -> 7
            key == "sci-fi" || key == "scifi" -> 8
            key == "horror" -> 9
            key == "drama" -> 10
            key.contains("anime") -> 37
            key.contains("short drama") -> 30
            key.contains("series") -> 2
            key == "movies" -> 1
            else -> null
        }
    }

    var isLoadingRemote by remember { mutableStateOf(false) }
    LaunchedEffect(selectedCategory, resolvedHongniuTypeId) {
        if (!selectedCategory.contains("Swahili", true) && !selectedCategory.startsWith("Country:", true) && !selectedCategory.startsWith("Year:", true)) {
            isLoadingRemote = true
            runCatching {
                MediaContentRepository.loadHongniuCategoryPage(resolvedHongniuTypeId, page = 1, pageSize = 50)
            }
            isLoadingRemote = false
        }
    }

    val rankedItems by androidx.compose.runtime.produceState<List<MediaContent>>(
        initialValue = emptyList(),
        key1 = selectedCategory,
        key2 = mediaCatalog.size,
        key3 = resolvedHongniuTypeId to isFamilyMode
    ) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            val safe = mediaCatalog.filter {
                it.published && !it.isSportsCategory &&
                    (!isFamilyMode || (!it.isAdult && it.contentTypeTag != "mature_romance" && !it.rating.equals("18+", true)))
            }
            val key = selectedCategory.trim()
            val filtered = when {
                key.equals("Popular", true) || key.equals("TOP100", true) || key.equals("All", true) || key.equals("Trending", true) -> safe
                key.contains("Swahili", true) -> safe.filter { isSwahiliNarratedItem(it) }
                key.contains("Anime", true) -> safe.filter { it.isAnime || it.genre.contains("Anime", true) }
                key.equals("Kids", true) -> safe.filter {
                    it.isKids ||
                        it.genre.contains("Animation", true) ||
                        it.genre.contains("Family", true) ||
                        it.genre.contains("Kids", true)
                }
                key.equals("Midnight", true) -> if (isFamilyMode) emptyList() else mediaCatalog.filter {
                    it.published && MediaContentRepository.isMidnightMedia(it)
                }
                key.equals("Hollywood", true) -> safe.filter { m ->
                    !isSwahiliNarratedItem(m) && (
                        m.originalLanguage.equals("en", true) ||
                            m.production.contains("USA", true) ||
                            m.production.contains("United States", true) ||
                            m.productionCountries.any { it.contains("United States", true) || it.equals("US", true) }
                        )
                }
                key.equals("Bollywood", true) -> safe.filter { m ->
                    m.originalLanguage.equals("hi", true) ||
                        m.production.contains("India", true) ||
                        m.productionCountries.any { it.contains("India", true) || it.equals("IN", true) }
                }
                key.equals("Nollywood", true) -> safe.filter { m ->
                    m.production.contains("Nigeria", true) ||
                        m.productionCountries.any { it.contains("Nigeria", true) || it.equals("NG", true) }
                }
                key.equals("K-Drama", true) -> safe.filter { m ->
                    !m.isVerticalShortDrama && (
                        m.originalLanguage.equals("ko", true) ||
                            m.production.contains("Korea", true) ||
                            m.productionCountries.any { it.contains("Korea", true) || it.equals("KR", true) }
                        )
                }
                key.equals("C-Drama", true) -> safe.filter { m ->
                    !m.isVerticalShortDrama && (
                        m.originalLanguage.equals("zh", true) ||
                            m.production.contains("China", true) ||
                            m.productionCountries.any { it.contains("China", true) || it.equals("CN", true) }
                        )
                }
                key.contains("Short Drama", true) || key.equals("ShortTV", true) -> safe.filter { it.isVerticalShortDrama || it.isShortDrama }
                key.equals("Series", true) || key.equals("TV", true) -> safe.filter { it.isSeries }
                key.equals("Movies", true) || key.equals("Movie", true) -> safe.filter { it.isMovie && !it.isSeries }
                key.startsWith("Country:", true) -> {
                    val c = key.substringAfter(":").trim()
                    safe.filter { m ->
                        m.productionCountries.any { it.contains(c, true) } ||
                            m.production.contains(c, true) ||
                            m.originalLanguage.equals(c, true)
                    }
                }
                key.startsWith("Year:", true) -> {
                    val y = key.substringAfter(":").trim()
                    safe.filter { it.releaseYear.contains(y, true) }
                }
                else -> safe.filter { m ->
                    (resolvedHongniuTypeId != null && m.providerCategoryId == resolvedHongniuTypeId) ||
                        m.primaryGenre.equals(key, true) ||
                        m.genre.contains(key, true) ||
                        m.subGenres.any { it.contains(key, true) }
                }
            }
            filtered
                .sortedByDescending {
                    (if (it.releaseYear.startsWith("2026")) 25 else if (it.releaseYear.startsWith("2025")) 15 else 0) +
                        (it.rating.toDoubleOrNull()?.times(4)?.toInt() ?: 20) +
                        (if (it.tmdbId > 0L) 10 else 0)
                }
                .distinctBy { it.id }
                .take(100)
        }
    }

    val cutoutTop = WindowInsets.displayCutout.asPaddingValues().calculateTopPadding()
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val safeTop = if (isTvDevice) 10.dp else maxOf(cutoutTop, statusTop, 22.dp) + 4.dp

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(NeliBackground)
            .windowInsetsPadding(WindowInsets.navigationBars)
            .testTag("genre_ranking_screen")
    ) {
        // ── MovieBox Ranking Header ──
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = safeTop, bottom = 10.dp, start = 8.dp, end = 14.dp)
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .size(48.dp)
                    .tvGeminiFocusable(shape = RoundedCornerShape(24.dp), onClick = onBack)
                    .testTag("genre_back_button")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back",
                    tint = NeliTextPrimary
                )
            }
            Text(
                text = "Ranking",
                color = NeliTextPrimary,
                fontSize = 18.sp,
                fontWeight = FontWeight.ExtraBold,
                modifier = Modifier.align(Alignment.Center)
            )
        }
        HorizontalDivider(color = Color.White.copy(alpha = 0.06f))

        val isAdultView = selectedCategory.contains("Midnight", true) ||
            selectedCategory.contains("Adult", true) ||
            selectedCategory.contains("18+", true)

        // ── MovieBox Split Sidebar + Ranked List ──
        Row(modifier = Modifier.fillMaxSize()) {
            // Left Vertical Sidebar (wider and crisper on Android TV)
            LazyColumn(
                modifier = Modifier
                    .width(if (isTvDevice) 164.dp else 96.dp)
                    .fillMaxHeight()
                    .background(Color(0xFF101016)),
                contentPadding = PaddingValues(vertical = 8.dp)
            ) {
                items(sidebarCategories, key = { "side_$it" }) { cat ->
                    val isSelected = selectedCategory.equals(cat, ignoreCase = true)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(if (isSelected) NeliBackground else Color.Transparent)
                            .tvGeminiFocusable(
                                shape = RoundedCornerShape(8.dp),
                                onClick = { selectedCategory = cat }
                            )
                            .clickable { selectedCategory = cat }
                            .padding(vertical = 14.dp, horizontal = if (isTvDevice) 12.dp else 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .width(3.dp)
                                .height(18.dp)
                                .clip(RoundedCornerShape(2.dp))
                                .background(if (isSelected) NeliMagenta else Color.Transparent)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = cat,
                            color = if (isSelected) NeliMagenta else NeliTextSecondary,
                            fontSize = if (isTvDevice) 14.sp else 13.sp,
                            fontWeight = if (isSelected) FontWeight.ExtraBold else FontWeight.Medium,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            // Right Ranked Movie Cards List
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                item(key = "ranking_category_heading") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = selectedCategory,
                            color = NeliTextPrimary,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                        if (isLoadingRemote) {
                            CircularProgressIndicator(
                                color = NeliMagenta,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }

                itemsIndexed(rankedItems, key = { _, m -> "rank_card_${selectedCategory}_${m.id}" }) { idx, media ->
                    val rank = idx + 1
                    val isMidnightItem = MediaContentRepository.isMidnightMedia(media)
                    val posterUrl = MediaContentRepository.resolveMediaImageUrlForContent(media, isBackdrop = false)
                    val badgeColor = when (rank) {
                        1 -> NeliMagenta
                        2 -> NeliWarmOrange
                        3 -> NeliGold
                        else -> Color(0xFF2B6CB0)
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .tvGeminiFocusable(shape = RoundedCornerShape(10.dp), onClick = { onMediaSelected(media) })
                            .clickable { onMediaSelected(media) }
                            .testTag("ranking_item_${media.id}"),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Poster with TOP 01 / TOP 02 / TOP 03 / 04 Badge
                        Box(
                            modifier = Modifier
                                .width(78.dp)
                                .aspectRatio(2f / 3f)
                                .clip(RoundedCornerShape(8.dp))
                                .background(
                                    Brush.verticalGradient(
                                        listOf(Color(0xFF231838), Color(0xFF141827))
                                    )
                                )
                        ) {
                            NeliCinemaArtworkImage(
                                mediaId = media.id,
                                primaryUrl = posterUrl,
                                secondaryUrl = MediaContentRepository.resolveMediaImageUrlForContent(media, isBackdrop = true),
                                isBackdrop = false,
                                contentDescription = media.title,
                                widthPx = 260,
                                heightPx = 390,
                                useAppLogoFallback = isMidnightItem,
                                modifier = Modifier.fillMaxSize()
                            )
                            Column(
                                modifier = Modifier
                                    .align(Alignment.TopStart)
                                    .clip(RoundedCornerShape(topStart = 8.dp, bottomEnd = 8.dp))
                                    .background(badgeColor)
                                    .padding(horizontal = 6.dp, vertical = 2.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                if (rank <= 3) {
                                    Text(
                                        text = "TOP",
                                        color = if (rank == 3) Color.Black else Color.White,
                                        fontSize = 8.sp,
                                        fontWeight = FontWeight.Black,
                                        lineHeight = 9.sp
                                    )
                                }
                                Text(
                                    text = rank.toString().padStart(2, '0'),
                                    color = if (rank == 3) Color.Black else Color.White,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Black,
                                    lineHeight = 13.sp
                                )
                            }
                        }

                        // Right Column: Title, Star Rating & Watch CTA Pill
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .height(114.dp),
                            verticalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    text = media.title,
                                    color = NeliTextPrimary,
                                    fontSize = 14.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = listOfNotNull(
                                        media.releaseYear.take(4).takeIf { it.isNotBlank() },
                                        media.primaryGenre.takeIf { it.isNotBlank() }
                                    ).joinToString(" • "),
                                    color = NeliTextSecondary,
                                    fontSize = 11.5.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                val ratingVal = media.rating.toDoubleOrNull()
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Star,
                                        contentDescription = null,
                                        tint = NeliGold,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        text = if (ratingVal != null && ratingVal > 0.0) "%.1f".format(ratingVal) else "HD",
                                        color = NeliGold,
                                        fontSize = 13.5.sp,
                                        fontWeight = FontWeight.ExtraBold
                                    )
                                }

                                Row(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(NeliLogoButtonBrush)
                                        .clickable { onMediaSelected(media) }
                                        .padding(horizontal = 12.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.PlayArrow,
                                        contentDescription = "Watch",
                                        tint = Color.White,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Text(
                                        text = "Watch",
                                        color = Color.White,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }
                    if (!isTvDevice && !isAdultView && (rank == 5 || rank == 12)) {
                        com.example.ads.NeliUnityBannerAd(
                            adTag = "genre_ranking_inline_$rank",
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 6.dp)
                        )
                    }
                }

                if (rankedItems.isEmpty() && !isLoadingRemote) {
                    item(key = "ranking_empty") {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 40.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "No titles found in $selectedCategory",
                                color = NeliTextSecondary,
                                fontSize = 13.5.sp
                            )
                        }
                    }
                }
            }
        }
    }
}
