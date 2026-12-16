package com.example.ui.tv

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.NeliSearchCoordinator
import com.example.data.SearchUiPhase
import com.example.model.LiveChannel
import com.example.model.MediaContent
import com.example.ui.theme.NeliGenreCyan
import com.example.ui.theme.NeliMagenta

@Composable
fun NeliTvSearchPage(
    channels: List<LiveChannel>,
    mediaCatalog: List<MediaContent>,
    onBack: () -> Unit,
    onSelectMedia: (MediaContent) -> Unit,
    onSelectChannel: (LiveChannel) -> Unit,
    modifier: Modifier = Modifier
) {
    val scope = rememberCoroutineScope()
    val coordinator = remember(scope) { NeliSearchCoordinator(scope = scope) }
    val uiState by coordinator.state.collectAsState()
    var query by rememberSaveable { mutableStateOf("") }

    LaunchedEffect(query, mediaCatalog, channels) {
        coordinator.updateQuery(
            rawQuery = query,
            localCatalog = mediaCatalog,
            channels = channels,
            allowMature = false
        )
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF06070B))
            .padding(horizontal = 40.dp, vertical = 24.dp)
            .testTag("tv_search_page"),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0xFF171A26))
                    .border(1.dp, Color.White.copy(alpha = 0.2f), RoundedCornerShape(14.dp))
                    .focusable()
                    .clickable(onClick = onBack)
                    .padding(horizontal = 18.dp, vertical = 14.dp)
                    .testTag("tv_search_back_button"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White)
                Text("Back", color = Color.White, fontWeight = FontWeight.Bold)
            }

            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                singleLine = true,
                placeholder = { Text("Search movies, series, cast, or Live TV...", color = Color(0xFF94A3B8)) },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = NeliGenreCyan) },
                modifier = Modifier
                    .weight(1f)
                    .testTag("tv_search_input"),
                shape = RoundedCornerShape(16.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = NeliMagenta,
                    unfocusedBorderColor = Color.White.copy(alpha = 0.25f),
                    focusedTextColor = Color.White,
                    unfocusedTextColor = Color.White,
                    cursorColor = NeliGenreCyan
                )
            )
        }

        when (uiState.phase) {
            SearchUiPhase.IDLE -> {
                Text(
                    text = "Type a movie title, actor, genre, year, or Live TV channel to search.",
                    color = Color(0xFF94A3B8),
                    fontSize = 16.sp,
                    modifier = Modifier.testTag("tv_search_idle_state")
                )
            }
            SearchUiPhase.LOADING -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("tv_search_loading_state"),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(color = NeliGenreCyan)
                }
            }
            SearchUiPhase.ERROR -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("tv_search_error_state"),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = uiState.errorMessage.ifBlank { "Search failed." },
                            color = Color.White,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold
                        )
                        OutlinedButton(
                            onClick = { coordinator.updateQuery(query, mediaCatalog, channels, allowMature = false) }
                        ) {
                            Text("Retry", color = NeliGenreCyan)
                        }
                    }
                }
            }
            SearchUiPhase.EMPTY -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("tv_search_empty_state"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "No results found for \"$query\"",
                        color = Color.White,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
            SearchUiPhase.PARTIAL, SearchUiPhase.COMPLETED -> {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 256.dp),
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("tv_search_results_grid"),
                    contentPadding = PaddingValues(bottom = 36.dp),
                    horizontalArrangement = Arrangement.spacedBy(20.dp),
                    verticalArrangement = Arrangement.spacedBy(22.dp)
                ) {
                    items(uiState.channelResults, key = { "tv_s_ch_${it.id}" }) { channel ->
                        TvLandscapeCard(
                            title = channel.name,
                            subtitle = "LIVE TV",
                            imageUrl = channel.thumbnailUrl,
                            testTag = "tv_search_channel_${channel.id}",
                            onClick = { onSelectChannel(channel) }
                        )
                    }
                    items(uiState.visibleMedia, key = { "tv_s_media_${it.id}" }) { media ->
                        TvLandscapeCard(
                            title = media.title,
                            subtitle = listOf(media.releaseYear, media.genre).filter { it.isNotBlank() }.joinToString(" • "),
                            imageUrl = media.backdropUrl.ifBlank { media.posterUrl },
                            testTag = "tv_search_media_${media.id}",
                            onClick = { onSelectMedia(media) }
                        )
                    }
                    if (uiState.hasMore) {
                        item(span = { GridItemSpan(maxLineSpan) }, key = "tv_search_load_more") {
                            Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                                OutlinedButton(onClick = { coordinator.loadMore() }) {
                                    Text("Load More", color = NeliGenreCyan, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
