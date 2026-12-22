package com.example.ui.components

import android.widget.Toast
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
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
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import coil.request.CachePolicy
import coil.request.ImageRequest
import com.example.data.CastFilmographyResult
import com.example.data.MediaContentRepository
import com.example.data.TmdbRepository
import com.example.model.MediaContent
import com.example.ui.theme.NeliBackground
import com.example.ui.theme.NeliGenreCyan
import com.example.ui.theme.NeliGold
import com.example.ui.theme.NeliLogoButtonBrush
import com.example.ui.theme.NeliMagenta
import com.example.ui.theme.NeliNeonCyan
import com.example.ui.theme.NeliSurface
import com.example.ui.theme.NeliTextPrimary
import com.example.ui.theme.NeliTextSecondary
import com.example.ui.tv.tvGeminiFocusable

private val castAvatarLookupSemaphore = Semaphore(2)

data class SelectedCastTarget(
    val name: String,
    val tmdbPersonId: Int = 0,
    val avatarUrl: String = ""
)

@Composable
fun NeliCategoryCastShowcaseSection(
    catalog: List<MediaContent>,
    activeHomeTab: String,
    onSelectCast: (SelectedCastTarget) -> Unit,
    modifier: Modifier = Modifier
) {
    val castCategoryTabs = remember(activeHomeTab) {
        when (activeHomeTab) {
            "ShortTV", "TV" -> listOf("Chinese", "Western", "K-Drama", "All Stars")
            "Anime" -> listOf("Anime", "Chinese", "Western", "All Stars")
            "Swahili" -> listOf("Swahili", "Western", "Chinese", "All Stars")
            "Midnight" -> listOf("Midnight", "Chinese", "Western")
            else -> listOf("Western", "Chinese", "K-Drama", "All Stars")
        }
    }

    var selectedCastCategory by rememberSaveable(activeHomeTab) {
        mutableStateOf(castCategoryTabs.firstOrNull() ?: "Western")
    }

    val catalogKey = remember(catalog.size, catalog.firstOrNull()?.id) {
        "${catalog.size}_${catalog.firstOrNull()?.id.orEmpty()}"
    }
    val profiles by produceState<List<MediaContentRepository.CategoryCastProfile>>(
        initialValue = emptyList(),
        key1 = catalogKey,
        key2 = selectedCastCategory
    ) {
        value = withContext(Dispatchers.Default) {
            MediaContentRepository.getCategoryCastProfiles(
                categoryKey = selectedCastCategory,
                catalog = catalog,
                limit = 12
            )
        }
    }

    if (profiles.isEmpty()) return

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("category_cast_showcase_section"),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "Stars & Cast",
                color = NeliTextPrimary,
                fontSize = 17.sp,
                fontWeight = FontWeight.ExtraBold
            )
            Text(
                text = "$selectedCastCategory Cinema",
                color = NeliGenreCyan,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.SemiBold
            )
        }

        // Category pills for Cast (Western, Chinese, K-Drama, All Stars, etc.)
        LazyRow(
            contentPadding = PaddingValues(horizontal = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(castCategoryTabs, key = { "cast_cat_$it" }) { cat ->
                val isSelected = selectedCastCategory == cat
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (isSelected) NeliMagenta.copy(alpha = 0.2f) else Color(0xFF1A1A22))
                        .border(
                            width = if (isSelected) 1.dp else 0.6.dp,
                            color = if (isSelected) NeliMagenta else Color.White.copy(alpha = 0.08f),
                            shape = RoundedCornerShape(8.dp)
                        )
                        .tvGeminiFocusable(
                            shape = RoundedCornerShape(8.dp),
                            onClick = { selectedCastCategory = cat }
                        )
                        .clickable { selectedCastCategory = cat }
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                        .testTag("cast_category_chip_${cat.lowercase().replace(" ", "_")}")
                ) {
                    Text(
                        text = cat,
                        color = if (isSelected) Color.White else NeliTextSecondary,
                        fontSize = 12.sp,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                    )
                }
            }
        }

        // Actor portrait cards row
        LazyRow(
            contentPadding = PaddingValues(horizontal = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            items(profiles, key = { "cast_profile_${selectedCastCategory}_${it.id}" }) { actor ->
                CategoryCastAvatarCard(
                    actor = actor,
                    onClick = {
                        onSelectCast(
                            SelectedCastTarget(
                                name = actor.name,
                                tmdbPersonId = actor.tmdbPersonId,
                                avatarUrl = actor.avatarUrl
                            )
                        )
                    }
                )
            }
        }
    }
}

@Composable
private fun CategoryCastAvatarCard(
    actor: MediaContentRepository.CategoryCastProfile,
    onClick: () -> Unit
) {
    val context = LocalContext.current
    var resolvedAvatar by remember(actor.id, actor.avatarUrl) { mutableStateOf(actor.avatarUrl) }
    var imageLoadFailed by remember(actor.id, resolvedAvatar) { mutableStateOf(false) }

    LaunchedEffect(actor.name, actor.avatarUrl) {
        if (resolvedAvatar.isBlank()) {
            val fetched = castAvatarLookupSemaphore.withPermit {
                TmdbRepository.resolvePersonProfileAvatarUrl(actor.name)
            }
            if (fetched.isNotBlank()) {
                resolvedAvatar = fetched
                imageLoadFailed = false
            }
        }
    }

    Column(
        modifier = Modifier
            .width(82.dp)
            .tvGeminiFocusable(shape = RoundedCornerShape(12.dp), onClick = onClick)
            .clickable(onClick = onClick)
            .testTag("cast_avatar_card_${actor.name.lowercase().replace(" ", "_")}"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Box(
            modifier = Modifier
                .size(66.dp)
                .clip(CircleShape)
                .background(
                    Brush.linearGradient(
                        listOf(Color(0xFF231838), Color(0xFF15192B))
                    )
                )
                .border(
                    width = 1.4.dp,
                    brush = if (actor.inAppPlayableCount > 0) {
                        Brush.linearGradient(listOf(NeliMagenta, NeliGenreCyan))
                    } else {
                        Brush.linearGradient(listOf(Color.White.copy(alpha = 0.22f), Color.White.copy(alpha = 0.1f)))
                    },
                    shape = CircleShape
                ),
            contentAlignment = Alignment.Center
        ) {
            if (resolvedAvatar.isNotBlank() && !imageLoadFailed) {
                AsyncImage(
                    model = remember(resolvedAvatar) {
                        ImageRequest.Builder(context)
                            .data(resolvedAvatar)
                            .size(160, 160)
                            .crossfade(false)
                            .diskCachePolicy(CachePolicy.ENABLED)
                            .memoryCachePolicy(CachePolicy.ENABLED)
                            .build()
                    },
                    onError = { imageLoadFailed = true },
                    contentDescription = actor.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Text(
                    text = actor.name.split(" ")
                        .take(2)
                        .mapNotNull { it.firstOrNull()?.uppercaseChar() }
                        .joinToString("")
                        .ifBlank { actor.name.take(1).uppercase() },
                    color = NeliGenreCyan,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Black
                )
            }
        }

        Text(
            text = actor.name,
            color = NeliTextPrimary,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )

        if (actor.inAppPlayableCount > 0) {
            Text(
                text = "${actor.inAppPlayableCount} in app",
                color = NeliNeonCyan,
                fontSize = 9.5.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1
            )
        }
    }
}

private data class CastFilmographyDisplayRow(
    val key: String,
    val title: String,
    val releaseYear: String,
    val posterUrl: String,
    val roleOrMeta: String,
    val rating: Double,
    val inAppPlayableMedia: MediaContent?
)

@Composable
fun NeliCastFilmographyDialog(
    target: SelectedCastTarget,
    catalog: List<MediaContent>,
    onPlayOrOpenMedia: (MediaContent) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var tmdbResult by remember(target.name, target.tmdbPersonId) {
        mutableStateOf<CastFilmographyResult?>(null)
    }
    var isLoadingTmdb by remember(target.name, target.tmdbPersonId) { mutableStateOf(true) }

    LaunchedEffect(target.name, target.tmdbPersonId) {
        isLoadingTmdb = true
        tmdbResult = TmdbRepository.fetchPersonFilmography(
            personName = target.name,
            tmdbPersonIdHint = target.tmdbPersonId
        )
        isLoadingTmdb = false
    }

    val inAppMatches = remember(target.name, catalog) {
        MediaContentRepository.findPlayableCatalogMoviesByPerson(target.name, catalog)
            .filter { it.hasPlayableStream }
    }

    val mergedRows = remember(inAppMatches, tmdbResult, catalog) {
        val rows = mutableListOf<CastFilmographyDisplayRow>()
        val coveredIds = mutableSetOf<String>()

        // 1. Always list playable in-app catalog matches first
        inAppMatches.forEach { m ->
            coveredIds.add(m.id)
            rows.add(
                CastFilmographyDisplayRow(
                    key = "inapp_${m.id}",
                    title = m.title,
                    releaseYear = m.releaseYear,
                    posterUrl = MediaContentRepository.resolveGuaranteedMediaImageUrl(
                        m.posterUrl,
                        m.backdropUrl,
                        m.streamUrl
                    ),
                    roleOrMeta = listOfNotNull(
                        m.primaryGenre.takeIf { it.isNotBlank() },
                        if (m.isSeries) "Series" else "Movie"
                    ).joinToString(" • "),
                    rating = m.rating.toDoubleOrNull() ?: 0.0,
                    inAppPlayableMedia = m
                )
            )
        }

        // 2. Append TMDB filmography credits, checking live whether each credit is playable in NeliPlay
        tmdbResult?.credits.orEmpty().forEach { credit ->
            val matchedInApp = MediaContentRepository.findCatalogMatchForCastCredit(
                tmdbId = credit.tmdbId,
                title = credit.title,
                isSeries = credit.mediaType == "tv",
                catalog = catalog
            )
            val playableMedia = matchedInApp?.takeIf { it.hasPlayableStream }
            if (playableMedia != null && playableMedia.id in coveredIds) {
                return@forEach
            }
            if (playableMedia != null) {
                coveredIds.add(playableMedia.id)
            }
            rows.add(
                CastFilmographyDisplayRow(
                    key = "tmdb_${credit.mediaType}_${credit.tmdbId}",
                    title = playableMedia?.title ?: credit.title,
                    releaseYear = credit.releaseYear.ifBlank { playableMedia?.releaseYear.orEmpty() },
                    posterUrl = credit.posterUrl.ifBlank {
                        playableMedia?.let {
                            MediaContentRepository.resolveGuaranteedMediaImageUrl(it.posterUrl, it.backdropUrl, it.streamUrl)
                        }.orEmpty()
                    },
                    roleOrMeta = credit.character.ifBlank { if (credit.mediaType == "tv") "TV Series" else "Movie" },
                    rating = credit.voteAverage,
                    inAppPlayableMedia = playableMedia
                )
            )
        }
        rows
    }

    val displayAvatar = tmdbResult?.profileUrl?.takeIf { it.isNotBlank() } ?: target.avatarUrl
    val displayName = tmdbResult?.name?.takeIf { it.isNotBlank() } ?: target.name

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .widthIn(max = 560.dp)
                .heightIn(max = 640.dp)
                .clip(RoundedCornerShape(22.dp))
                .background(NeliBackground)
                .border(
                    1.dp,
                    Brush.linearGradient(listOf(NeliMagenta.copy(alpha = 0.65f), NeliGenreCyan.copy(alpha = 0.65f))),
                    RoundedCornerShape(22.dp)
                )
                .padding(16.dp)
                .testTag("cast_filmography_dialog"),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(58.dp)
                        .clip(CircleShape)
                        .background(NeliSurface)
                        .border(1.5.dp, NeliMagenta, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    if (displayAvatar.isNotBlank()) {
                        AsyncImage(
                            model = displayAvatar,
                            contentDescription = displayName,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Text(
                            text = displayName.take(1).uppercase(),
                            color = NeliGenreCyan,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Black
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = displayName,
                        color = Color.White,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val playableCount = mergedRows.count { it.inAppPlayableMedia != null }
                    Text(
                        text = "${tmdbResult?.knownForDepartment ?: "Actor"} • $playableCount playable in NeliPlay",
                        color = NeliGenreCyan,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF1E1E28))
                        .testTag("close_cast_filmography_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Close",
                        tint = Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            if (!tmdbResult?.biography.isNullOrBlank()) {
                Text(
                    text = tmdbResult!!.biography,
                    color = NeliTextSecondary,
                    fontSize = 12.sp,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    lineHeight = 17.sp
                )
            }

            HorizontalDivider(color = Color.White.copy(alpha = 0.08f))

            if (isLoadingTmdb && mergedRows.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(180.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(color = NeliMagenta, strokeWidth = 2.5.dp)
                }
            } else if (mergedRows.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(140.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "No filmography credits found yet for $displayName.",
                        color = NeliTextSecondary,
                        fontSize = 13.sp,
                        textAlign = TextAlign.Center
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(mergedRows, key = { it.key }) { row ->
                        val playable = row.inAppPlayableMedia
                        val isPlayable = playable != null
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (isPlayable) Color(0xFF171722) else Color(0xFF111118))
                                .border(
                                    0.7.dp,
                                    if (isPlayable) NeliMagenta.copy(alpha = 0.45f) else Color.White.copy(alpha = 0.06f),
                                    RoundedCornerShape(12.dp)
                                )
                                .clickable {
                                    if (playable != null) {
                                        onDismiss()
                                        onPlayOrOpenMedia(playable)
                                    } else {
                                        Toast.makeText(
                                            context,
                                            "${row.title} is not available for streaming in NeliPlay yet.",
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    }
                                }
                                .padding(10.dp)
                                .testTag("cast_credit_row_${row.key}"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(52.dp)
                                    .aspectRatio(2f / 3f)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(Color(0xFF1E1E28)),
                                contentAlignment = Alignment.Center
                            ) {
                                if (row.posterUrl.isNotBlank()) {
                                    AsyncImage(
                                        model = ImageRequest.Builder(context)
                                            .data(row.posterUrl)
                                            .size(160, 240)
                                            .crossfade(false)
                                            .build(),
                                        contentDescription = row.title,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                } else {
                                    Text(
                                        text = row.title.take(1).uppercase(),
                                        color = NeliTextSecondary,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }

                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = row.title,
                                    color = if (isPlayable) Color.White else NeliTextSecondary,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    if (row.releaseYear.isNotBlank()) {
                                        Text(
                                            text = row.releaseYear,
                                            color = NeliTextSecondary,
                                            fontSize = 11.5.sp
                                        )
                                    }
                                    if (row.rating > 0.1) {
                                        Icon(
                                            imageVector = Icons.Default.Star,
                                            contentDescription = null,
                                            tint = NeliGold,
                                            modifier = Modifier.size(11.dp)
                                        )
                                        Text(
                                            text = "%.1f".format(row.rating),
                                            color = NeliGold,
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                    if (row.roleOrMeta.isNotBlank()) {
                                        Text(
                                            text = "• ${row.roleOrMeta}",
                                            color = NeliTextSecondary.copy(alpha = 0.8f),
                                            fontSize = 11.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }

                            if (isPlayable) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(18.dp))
                                        .background(NeliLogoButtonBrush)
                                        .padding(horizontal = 10.dp, vertical = 6.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.PlayArrow,
                                            contentDescription = "Play ${row.title}",
                                            tint = Color.White,
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Text(
                                            text = "Play",
                                            color = Color.White,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.ExtraBold
                                        )
                                    }
                                }
                            } else {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(Color.White.copy(alpha = 0.06f))
                                        .padding(horizontal = 8.dp, vertical = 5.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Block,
                                            contentDescription = "Not playable in app",
                                            tint = NeliTextSecondary,
                                            modifier = Modifier.size(12.dp)
                                        )
                                        Text(
                                            text = "Not in App",
                                            color = NeliTextSecondary,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
