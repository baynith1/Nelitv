package com.example.ui.tv

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.R
import com.example.model.LiveChannel
import com.example.model.MediaContent
import com.example.ui.theme.NeliGenreCyan
import com.example.ui.theme.NeliMagenta

@Composable
fun NeliTvHomePage(
    channels: List<LiveChannel>,
    mediaCatalog: List<MediaContent>,
    onOpenSearch: () -> Unit,
    onSelectMedia: (MediaContent) -> Unit,
    onSelectChannel: (LiveChannel) -> Unit,
    modifier: Modifier = Modifier
) {
    val safeMedia = remember(mediaCatalog) {
        mediaCatalog
            .filter { it.published && !it.isAdultContent }
            .sortedWith(
                compareByDescending<MediaContent> { it.hasPlayableStream }
                    .thenByDescending { it.posterUrl.contains("image.tmdb.org", ignoreCase = true) }
                    .thenByDescending { it.releaseYear.take(4).toIntOrNull() ?: 0 }
            )
    }
    val heroItem = remember(safeMedia) { safeMedia.firstOrNull { it.backdropUrl.isNotBlank() || it.posterUrl.isNotBlank() } ?: safeMedia.firstOrNull() }
    val trendingMovies = remember(safeMedia) { safeMedia.filter { !it.isSeries }.take(24) }
    val seriesRow = remember(safeMedia) { safeMedia.filter { it.isSeries }.take(24) }
    val swahiliRow = remember(safeMedia) { safeMedia.filter { it.narrated }.take(24) }
    val liveRow = remember(channels) { channels.filter { it.streamUrl.isNotBlank() }.take(24) }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF06070B))
            .testTag("tv_home_page"),
        contentPadding = PaddingValues(bottom = 48.dp),
        verticalArrangement = Arrangement.spacedBy(24.dp)
    ) {
        // Minimal TV Top Bar: TV Banner logo + Search action button
        item(key = "tv_minimal_top_bar") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 40.dp, vertical = 20.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Image(
                    painter = painterResource(id = R.drawable.tv_banner),
                    contentDescription = "NeliPlay TV",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .height(42.dp)
                        .clip(RoundedCornerShape(8.dp))
                )

                var isSearchFocused by remember { mutableStateOf(false) }
                val searchScale by animateFloatAsState(
                    targetValue = if (isSearchFocused) 1.05f else 1f,
                    animationSpec = tween(180),
                    label = "tv_search_btn_scale"
                )
                Row(
                    modifier = Modifier
                        .scale(searchScale)
                        .clip(RoundedCornerShape(24.dp))
                        .background(if (isSearchFocused) NeliMagenta else Color(0xFF171A26))
                        .border(
                            width = if (isSearchFocused) 2.dp else 1.dp,
                            color = if (isSearchFocused) Color.White else Color.White.copy(alpha = 0.2f),
                            shape = RoundedCornerShape(24.dp)
                        )
                        .onFocusChanged { isSearchFocused = it.isFocused }
                        .focusable()
                        .clickable(onClick = onOpenSearch)
                        .padding(horizontal = 22.dp, vertical = 12.dp)
                        .testTag("tv_home_search_button"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Search,
                        contentDescription = "Search",
                        tint = Color.White,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = "Search",
                        color = Color.White,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        // 16:9 Featured Hero Card
        if (heroItem != null) {
            item(key = "tv_hero_16_9") {
                var heroFocused by remember { mutableStateOf(false) }
                val heroScale by animateFloatAsState(
                    targetValue = if (heroFocused) 1.02f else 1f,
                    animationSpec = tween(180),
                    label = "tv_hero_scale"
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 40.dp)
                        .height(300.dp)
                        .scale(heroScale)
                        .clip(RoundedCornerShape(20.dp))
                        .background(Color(0xFF12141E))
                        .border(
                            width = if (heroFocused) 3.dp else 1.dp,
                            color = if (heroFocused) Color.White else Color.White.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(20.dp)
                        )
                        .onFocusChanged { heroFocused = it.isFocused }
                        .focusable()
                        .clickable { onSelectMedia(heroItem) }
                        .testTag("tv_home_hero_card")
                ) {
                    AsyncImage(
                        model = ImageRequest.Builder(LocalContext.current)
                            .data(heroItem.backdropUrl.ifBlank { heroItem.posterUrl })
                            .crossfade(true)
                            .build(),
                        contentDescription = heroItem.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.horizontalGradient(
                                    colors = listOf(Color(0xEE06070B), Color(0x8806070B), Color.Transparent)
                                )
                            )
                    )
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(28.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = heroItem.title,
                            color = Color.White,
                            fontSize = 28.sp,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = listOf(heroItem.releaseYear, heroItem.genre, heroItem.rating.takeIf { it.isNotBlank() }?.let { "★ $it" })
                                .filterNotNull()
                                .filter { it.isNotBlank() }
                                .joinToString(" • "),
                            color = NeliGenreCyan,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .background(NeliMagenta)
                                .padding(horizontal = 20.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Default.PlayArrow, contentDescription = null, tint = Color.White)
                            Text("Watch Now", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                        }
                    }
                }
            }
        }

        // 16:9 Landscape Live TV Row
        if (liveRow.isNotEmpty()) {
            item(key = "tv_row_live") {
                TvLandscapeRowHeader(title = "Live TV Channels")
                Spacer(modifier = Modifier.height(10.dp))
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 40.dp),
                    horizontalArrangement = Arrangement.spacedBy(18.dp)
                ) {
                    items(liveRow, key = { "tv_live_${it.id}" }) { channel ->
                        TvLandscapeCard(
                            title = channel.name,
                            subtitle = "LIVE",
                            imageUrl = channel.thumbnailUrl,
                            testTag = "tv_live_card_${channel.id}",
                            onClick = { onSelectChannel(channel) }
                        )
                    }
                }
            }
        }

        // 16:9 Landscape Movies Row
        if (trendingMovies.isNotEmpty()) {
            item(key = "tv_row_movies") {
                TvLandscapeRowHeader(title = "Trending Movies")
                Spacer(modifier = Modifier.height(10.dp))
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 40.dp),
                    horizontalArrangement = Arrangement.spacedBy(18.dp)
                ) {
                    items(trendingMovies, key = { "tv_movie_${it.id}" }) { media ->
                        TvLandscapeCard(
                            title = media.title,
                            subtitle = listOf(media.releaseYear, media.genre).filter { it.isNotBlank() }.joinToString(" • "),
                            imageUrl = media.backdropUrl.ifBlank { media.posterUrl },
                            testTag = "tv_movie_card_${media.id}",
                            onClick = { onSelectMedia(media) }
                        )
                    }
                }
            }
        }

        // 16:9 Landscape Series Row
        if (seriesRow.isNotEmpty()) {
            item(key = "tv_row_series") {
                TvLandscapeRowHeader(title = "Popular Series")
                Spacer(modifier = Modifier.height(10.dp))
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 40.dp),
                    horizontalArrangement = Arrangement.spacedBy(18.dp)
                ) {
                    items(seriesRow, key = { "tv_series_${it.id}" }) { media ->
                        TvLandscapeCard(
                            title = media.title,
                            subtitle = listOf(media.releaseYear, "Series").filter { it.isNotBlank() }.joinToString(" • "),
                            imageUrl = media.backdropUrl.ifBlank { media.posterUrl },
                            testTag = "tv_series_card_${media.id}",
                            onClick = { onSelectMedia(media) }
                        )
                    }
                }
            }
        }

        // 16:9 Landscape Swahili Cinema Row
        if (swahiliRow.isNotEmpty()) {
            item(key = "tv_row_swahili") {
                TvLandscapeRowHeader(title = "Swahili Narrated")
                Spacer(modifier = Modifier.height(10.dp))
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 40.dp),
                    horizontalArrangement = Arrangement.spacedBy(18.dp)
                ) {
                    items(swahiliRow, key = { "tv_sw_${it.id}" }) { media ->
                        TvLandscapeCard(
                            title = media.title,
                            subtitle = "Swahili • ${media.releaseYear.ifBlank { "HD" }}",
                            imageUrl = media.backdropUrl.ifBlank { media.posterUrl },
                            testTag = "tv_swahili_card_${media.id}",
                            onClick = { onSelectMedia(media) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun TvLandscapeRowHeader(title: String) {
    Text(
        text = title,
        color = Color.White,
        fontSize = 20.sp,
        fontWeight = FontWeight.ExtraBold,
        modifier = Modifier.padding(horizontal = 40.dp)
    )
}

/**
 * Strict 16:9 landscape TV card with 1.05x / 180ms D-Pad focus elevation & border.
 */
@Composable
internal fun TvLandscapeCard(
    title: String,
    subtitle: String,
    imageUrl: String,
    testTag: String,
    onClick: () -> Unit
) {
    var isFocused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = if (isFocused) 1.05f else 1.0f,
        animationSpec = tween(durationMillis = 180),
        label = "tv_card_focus_scale"
    )

    Column(
        modifier = Modifier
            .width(256.dp)
            .scale(scale)
            .onFocusChanged { isFocused = it.isFocused }
            .focusable()
            .clickable(onClick = onClick)
            .testTag(testTag),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(14.dp))
                .background(Color(0xFF141824))
                .border(
                    width = if (isFocused) 3.dp else 1.dp,
                    color = if (isFocused) Color.White else Color.White.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(14.dp)
                )
        ) {
            val cardContext = LocalContext.current
            AsyncImage(
                model = remember(imageUrl) {
                    ImageRequest.Builder(cardContext)
                        .data(imageUrl)
                        .size(480, 270)
                        .crossfade(false)
                        .build()
                },
                contentDescription = title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color.Transparent, Color(0xCC06070B))
                        )
                    )
            )
            if (subtitle.isNotBlank()) {
                Text(
                    text = subtitle,
                    color = NeliGenreCyan,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(10.dp)
                )
            }
        }
        Text(
            text = title,
            color = if (isFocused) Color.White else Color(0xFFD6DCE8),
            fontSize = 14.sp,
            fontWeight = if (isFocused) FontWeight.ExtraBold else FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
