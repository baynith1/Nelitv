package com.example.ui.components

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
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.data.DownloadsRecommendationBundle
import com.example.data.MediaContentRepository
import com.example.data.PersonalizedGenreShelf
import com.example.data.TasteBucket
import com.example.model.MediaContent
import com.example.ui.theme.NeliBorder
import com.example.ui.theme.NeliGenreCyan
import com.example.ui.theme.NeliGold
import com.example.ui.theme.NeliLogoButtonBrush
import com.example.ui.theme.NeliLogoVerticalBarBrush
import com.example.ui.theme.NeliMagenta
import com.example.ui.theme.NeliScreenProfile
import com.example.ui.theme.NeliSurface
import com.example.ui.theme.NeliSurfaceVariant
import com.example.ui.theme.NeliTextPrimary
import com.example.ui.theme.NeliTextSecondary

/**
 * Adds the multi-genre, taste-personalized "Recommended For You" section
 * directly into the Downloads screen's [LazyColumn].
 */
fun LazyListScope.downloadsPersonalizedRecommendationsSection(
    bundle: DownloadsRecommendationBundle,
    selectedBucket: TasteBucket?,
    expandedGenreItems: List<MediaContent>,
    downloadedIds: Set<String>,
    downloadProgress: Map<String, Int>,
    isOfflineMode: Boolean,
    screenProfile: NeliScreenProfile,
    onSelectBucket: (TasteBucket?) -> Unit,
    onPlayMedia: (MediaContent) -> Unit,
    onDownloadMedia: (MediaContent) -> Unit
) {
    if (bundle.shelves.isEmpty() && expandedGenreItems.isEmpty()) return

    // 1. Section Header + User Taste Detection Status Pill
    item(key = "downloads_recommended_header") {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .width(4.dp)
                        .height(34.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(NeliLogoVerticalBarBrush)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "Recommended For You",
                            color = NeliTextPrimary,
                            fontSize = if (screenProfile.isSmallPhone) 16.sp else 17.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (bundle.hasPersonalHistory) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(NeliMagenta.copy(alpha = 0.18f))
                                    .border(0.8.dp, NeliMagenta.copy(alpha = 0.5f), RoundedCornerShape(50))
                                    .padding(horizontal = 7.dp, vertical = 2.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.AutoAwesome,
                                        contentDescription = "Personalized taste",
                                        tint = NeliMagenta,
                                        modifier = Modifier.size(11.dp)
                                    )
                                    Text(
                                        text = "FOR YOU",
                                        color = NeliMagenta,
                                        fontSize = 9.sp,
                                        fontWeight = FontWeight.Black,
                                        letterSpacing = 0.5.sp
                                    )
                                }
                            }
                        }
                    }
                    Text(
                        text = if (isOfflineMode) {
                            "Offline mode • Tap Play on saved movies & series"
                        } else {
                            bundle.detectedTasteSummary
                        },
                        color = NeliTextSecondary,
                        fontSize = 11.5.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // 2. Interactive Genre Filter Chips ordered by what the user likes most
            if (bundle.availableChipBuckets.isNotEmpty()) {
                LazyRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("downloads_taste_chips_row"),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(vertical = 2.dp)
                ) {
                    item(key = "taste_chip_all") {
                        TasteFilterChip(
                            label = "All For You",
                            isSelected = selectedBucket == null,
                            accentColor = NeliMagenta,
                            isTopTaste = false,
                            onClick = { onSelectBucket(null) },
                            modifier = Modifier.testTag("downloads_genre_chip_all")
                        )
                    }
                    items(
                        items = bundle.availableChipBuckets,
                        key = { "taste_chip_${it.id}" }
                    ) { bucket ->
                        val isTopDetected = bundle.hasPersonalHistory &&
                            bundle.topDetectedBuckets.firstOrNull() == bucket
                        TasteFilterChip(
                            label = bucket.label,
                            isSelected = selectedBucket == bucket,
                            accentColor = Color(bucket.accentColorHex),
                            isTopTaste = isTopDetected,
                            onClick = {
                                if (selectedBucket == bucket) {
                                    onSelectBucket(null)
                                } else {
                                    onSelectBucket(bucket)
                                }
                            },
                            modifier = Modifier.testTag("downloads_genre_chip_${bucket.id}")
                        )
                    }
                }
            }
        }
    }

    // 3. Content: Either All Multi-Genre Personalized Shelves OR Expanded Single Genre Grid
    if (selectedBucket == null) {
        items(
            items = bundle.shelves,
            key = { it.id }
        ) { shelf ->
            PersonalizedGenreShelfRow(
                shelf = shelf,
                downloadedIds = downloadedIds,
                downloadProgress = downloadProgress,
                isOfflineMode = isOfflineMode,
                screenProfile = screenProfile,
                onSeeAll = shelf.bucket?.let { bucket -> { onSelectBucket(bucket) } },
                onPlayMedia = onPlayMedia,
                onDownloadMedia = onDownloadMedia
            )
        }
    } else {
        item(key = "downloads_expanded_genre_header_${selectedBucket.id}") {
            val accent = Color(selectedBucket.accentColorHex)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(NeliSurface)
                    .border(0.8.dp, accent.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = selectedBucket.label,
                        color = NeliTextPrimary,
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${expandedGenreItems.size} titles • ${selectedBucket.subtitle}",
                        color = NeliTextSecondary,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(50))
                        .background(NeliSurfaceVariant)
                        .border(0.8.dp, NeliBorder, RoundedCornerShape(50))
                        .clickable { onSelectBucket(null) }
                        .padding(horizontal = 12.dp, vertical = 7.dp)
                        .testTag("downloads_genre_show_all_btn"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "All Genres",
                        color = NeliTextPrimary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        val cols = if (screenProfile.isTablet) 4 else 3
        val rows = expandedGenreItems.chunked(cols)
        itemsIndexed(
            items = rows,
            key = { idx, row -> "dl_genre_grid_${selectedBucket.id}_${idx}_${row.firstOrNull()?.id.orEmpty()}" }
        ) { _, rowItems ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                rowItems.forEach { rec ->
                    DownloadsRecommendationPosterCard(
                        media = rec,
                        isDownloaded = rec.id in downloadedIds,
                        downloadPct = downloadProgress[rec.id],
                        isOfflineMode = isOfflineMode,
                        accentColor = Color(selectedBucket.accentColorHex),
                        onPlay = { onPlayMedia(rec) },
                        onDownload = { onDownloadMedia(rec) },
                        modifier = Modifier.weight(1f)
                    )
                }
                repeat(cols - rowItems.size) {
                    Spacer(modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun TasteFilterChip(
    label: String,
    isSelected: Boolean,
    accentColor: Color,
    isTopTaste: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(50))
            .then(
                if (isSelected) {
                    Modifier.background(NeliLogoButtonBrush)
                } else {
                    Modifier
                        .background(NeliSurfaceVariant)
                        .border(
                            width = 0.9.dp,
                            color = if (isTopTaste) accentColor.copy(alpha = 0.6f) else NeliBorder,
                            shape = RoundedCornerShape(50)
                        )
                }
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 9.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            if (isTopTaste && !isSelected) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(accentColor)
                )
            }
            Text(
                text = label,
                color = if (isSelected) Color.White else NeliTextPrimary,
                fontSize = 12.sp,
                fontWeight = if (isSelected) FontWeight.ExtraBold else FontWeight.SemiBold,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun PersonalizedGenreShelfRow(
    shelf: PersonalizedGenreShelf,
    downloadedIds: Set<String>,
    downloadProgress: Map<String, Int>,
    isOfflineMode: Boolean,
    screenProfile: NeliScreenProfile,
    onSeeAll: (() -> Unit)?,
    onPlayMedia: (MediaContent) -> Unit,
    onDownloadMedia: (MediaContent) -> Unit
) {
    val accent = Color(shelf.accentColorHex)
    val cardWidth: Dp = if (screenProfile.isTablet) 138.dp else if (screenProfile.isSmallPhone) 118.dp else 128.dp

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp)
            .testTag("downloads_shelf_${shelf.id}"),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .width(3.5.dp)
                        .height(26.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(accent)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = shelf.title,
                            color = NeliTextPrimary,
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (!shelf.badge.isNullOrBlank()) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(5.dp))
                                    .background(accent.copy(alpha = 0.18f))
                                    .border(0.6.dp, accent.copy(alpha = 0.55f), RoundedCornerShape(5.dp))
                                    .padding(horizontal = 5.dp, vertical = 1.5.dp)
                            ) {
                                Text(
                                    text = shelf.badge,
                                    color = accent,
                                    fontSize = 8.5.sp,
                                    fontWeight = FontWeight.Black,
                                    letterSpacing = 0.4.sp
                                )
                            }
                        }
                    }
                    Text(
                        text = shelf.subtitle,
                        color = NeliTextSecondary,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (onSeeAll != null) {
                Row(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(onClick = onSeeAll)
                        .padding(horizontal = 6.dp, vertical = 6.dp)
                        .testTag("downloads_shelf_see_all_${shelf.id}"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "See all",
                        color = accent,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = "See all ${shelf.title}",
                        tint = accent,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }

        LazyRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(
                items = shelf.items,
                key = { "${shelf.id}_${it.id}" }
            ) { rec ->
                DownloadsRecommendationPosterCard(
                    media = rec,
                    isDownloaded = rec.id in downloadedIds,
                    downloadPct = downloadProgress[rec.id],
                    isOfflineMode = isOfflineMode,
                    accentColor = accent,
                    onPlay = { onPlayMedia(rec) },
                    onDownload = { onDownloadMedia(rec) },
                    modifier = Modifier.width(cardWidth)
                )
            }
        }
    }
}

@Composable
private fun DownloadsRecommendationPosterCard(
    media: MediaContent,
    isDownloaded: Boolean,
    downloadPct: Int?,
    isOfflineMode: Boolean,
    accentColor: Color,
    onPlay: () -> Unit,
    onDownload: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val posterUrl = remember(media.id, media.posterUrl, media.backdropUrl, media.streamUrl) {
        MediaContentRepository.resolveGuaranteedMediaImageUrl(
            media.posterUrl,
            media.backdropUrl,
            media.streamUrl
        )
    }
    val imageRequest = remember(media.id, posterUrl) {
        ImageRequest.Builder(context)
            .data(posterUrl)
            .size(240, 360)
            .crossfade(false)
            .build()
    }
    val canPlayNow = isDownloaded || (!isOfflineMode && media.hasPlayableStream)
    val canDownloadRec = !isOfflineMode && !isDownloaded && media.isDownloadPermitted
    val cleanRating = remember(media.rating) {
        media.rating.toDoubleOrNull()?.takeIf { it > 0.0 }?.let { String.format(java.util.Locale.US, "%.1f", it) }
    }
    val typeTag = remember(media.isAnime, media.isSeries, media.isSwahiliNarratedMovie) {
        when {
            media.isAnime -> "ANIME"
            media.isSwahiliNarratedMovie -> "SWAHILI"
            media.isSeries -> "SERIES"
            else -> null
        }
    }

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(NeliSurface.copy(alpha = 0.85f))
            .border(0.6.dp, NeliBorder, RoundedCornerShape(12.dp))
            .padding(5.dp)
            .testTag("downloads_recommended_card_${media.id}"),
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .clip(RoundedCornerShape(9.dp))
                .background(NeliSurfaceVariant)
                .clickable(enabled = canPlayNow) { onPlay() }
        ) {
            AsyncImage(
                model = imageRequest,
                contentDescription = media.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )

            // Bottom dark vignette for legible badges
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp)
                    .align(Alignment.BottomCenter)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.78f))
                        )
                    )
            )

            // Top-left: Saved or Type tag
            if (isDownloaded) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(4.dp)
                        .clip(RoundedCornerShape(5.dp))
                        .background(NeliGenreCyan.copy(alpha = 0.92f))
                        .padding(horizontal = 5.dp, vertical = 1.5.dp)
                ) {
                    Text(
                        text = "SAVED",
                        color = Color.Black,
                        fontSize = 8.sp,
                        fontWeight = FontWeight.Black
                    )
                }
            } else if (typeTag != null) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(4.dp)
                        .clip(RoundedCornerShape(5.dp))
                        .background(Color.Black.copy(alpha = 0.72f))
                        .border(0.6.dp, accentColor.copy(alpha = 0.7f), RoundedCornerShape(5.dp))
                        .padding(horizontal = 5.dp, vertical = 1.5.dp)
                ) {
                    Text(
                        text = typeTag,
                        color = Color.White,
                        fontSize = 7.5.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
            }

            // Top-right: TMDB Rating pill
            if (cleanRating != null) {
                Row(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(4.dp)
                        .clip(RoundedCornerShape(5.dp))
                        .background(Color.Black.copy(alpha = 0.72f))
                        .padding(horizontal = 4.dp, vertical = 1.5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Star,
                        contentDescription = null,
                        tint = NeliGold,
                        modifier = Modifier.size(9.dp)
                    )
                    Text(
                        text = cleanRating,
                        color = Color.White,
                        fontSize = 8.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            // Bottom-left: Release Year & Primary Genre micro-line
            val metaText = remember(media.releaseYear, media.primaryGenre) {
                listOfNotNull(
                    media.releaseYear.take(4).takeIf { it.length == 4 },
                    media.primaryGenre.takeIf { it.isNotBlank() }
                ).joinToString(" • ")
            }
            if (metaText.isNotBlank()) {
                Text(
                    text = metaText,
                    color = Color.White.copy(alpha = 0.9f),
                    fontSize = 8.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(horizontal = 5.dp, vertical = 4.dp)
                )
            }
        }

        Text(
            text = media.title,
            color = NeliTextPrimary,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 2.dp)
        )

        // Play & Save action buttons with accessible touch targets
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .minimumInteractiveComponentSize()
                    .height(30.dp)
                    .clip(RoundedCornerShape(7.dp))
                    .background(
                        if (canPlayNow) NeliGenreCyan.copy(alpha = 0.16f)
                        else Color.White.copy(alpha = 0.05f)
                    )
                    .border(
                        0.7.dp,
                        if (canPlayNow) NeliGenreCyan.copy(alpha = 0.6f) else NeliBorder,
                        RoundedCornerShape(7.dp)
                    )
                    .clickable(enabled = canPlayNow) { onPlay() }
                    .testTag("downloads_recommended_play_${media.id}"),
                contentAlignment = Alignment.Center
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.PlayArrow,
                        contentDescription = "Play ${media.title}",
                        tint = if (canPlayNow) NeliGenreCyan else NeliTextSecondary,
                        modifier = Modifier.size(13.dp)
                    )
                    Text(
                        text = "Play",
                        color = if (canPlayNow) NeliGenreCyan else NeliTextSecondary,
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .minimumInteractiveComponentSize()
                    .height(30.dp)
                    .clip(RoundedCornerShape(7.dp))
                    .background(
                        when {
                            isDownloaded -> Color(0xFF10B981).copy(alpha = 0.18f)
                            canDownloadRec -> NeliMagenta.copy(alpha = 0.2f)
                            else -> Color.White.copy(alpha = 0.05f)
                        }
                    )
                    .border(
                        0.7.dp,
                        when {
                            isDownloaded -> Color(0xFF10B981).copy(alpha = 0.55f)
                            canDownloadRec -> NeliMagenta.copy(alpha = 0.65f)
                            else -> NeliBorder
                        },
                        RoundedCornerShape(7.dp)
                    )
                    .clickable(enabled = canDownloadRec && downloadPct == null) { onDownload() }
                    .testTag("downloads_recommended_dl_${media.id}"),
                contentAlignment = Alignment.Center
            ) {
                when {
                    downloadPct != null && downloadPct in 0..99 -> Text(
                        text = "$downloadPct%",
                        color = Color.White,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Black
                    )
                    isDownloaded -> Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.DownloadDone,
                            contentDescription = "${media.title} downloaded",
                            tint = Color(0xFF34D399),
                            modifier = Modifier.size(12.dp)
                        )
                        Text(
                            text = "Saved",
                            color = Color(0xFF34D399),
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    else -> Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Download,
                            contentDescription = "Download ${media.title}",
                            tint = if (canDownloadRec) NeliMagenta else NeliTextSecondary,
                            modifier = Modifier.size(12.dp)
                        )
                        Text(
                            text = "Save",
                            color = if (canDownloadRec) NeliMagenta else NeliTextSecondary,
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}
