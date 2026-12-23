package com.example.ui.tv

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.HighQuality
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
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
import com.example.data.EpisodeProgressSnapshot
import com.example.data.NeliWatchProgressManager
import com.example.model.LiveChannel
import com.example.ui.theme.NeliBlackBlueBorder
import com.example.ui.theme.NeliBlackBlueDeep
import com.example.ui.theme.NeliBlackBlueElevated
import com.example.ui.theme.NeliBlackBlueSurface
import com.example.ui.theme.NeliLiveRed
import com.example.ui.theme.NeliPink
import com.example.ui.theme.NeliPinkOrangeBrush
import com.example.ui.theme.NeliWarmOrange

enum class TvPlayerActivePanel {
    NONE,
    EPISODES,
    SETTINGS,
    LIVE_CHANNELS
}

enum class TvPlayerAspectMode(val label: String) {
    FIT("Fit"),
    ZOOM("Zoom"),
    FILL("Fill")
}

data class TvTrackChoice(
    val id: String,
    val label: String,
    val languageCode: String? = null,
    val heightPx: Int = 0
)

/**
 * Full-width YouTube-TV timeline scrub bar with floating Seek Preview card
 * (artwork preview + target timestamp + relative delta + confirm hint).
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun TvSeekTimelineWithPreview(
    currentPosMs: Long,
    durationMs: Long,
    bufferedPosMs: Long,
    isSeekingMode: Boolean,
    seekPreviewMs: Long,
    previewImageUrl: String,
    modifier: Modifier = Modifier,
    timelineFocusRequester: FocusRequester? = null,
    downFocusRequester: FocusRequester? = null,
    onTimelineFocusChanged: (Boolean) -> Unit = {},
    onSeekStep: (direction: Int, repeatCount: Int) -> Unit = { _, _ -> },
    onSeekConfirm: () -> Unit = {}
) {
    var isTimelineFocused by remember { mutableStateOf(false) }
    val isActive = isSeekingMode || isTimelineFocused
    val safeDuration = durationMs.coerceAtLeast(1L)
    val displayPos = if (isSeekingMode) seekPreviewMs else currentPosMs
    val playedFraction = (displayPos.toFloat() / safeDuration.toFloat()).coerceIn(0f, 1f)
    val bufferedFraction = (bufferedPosMs.toFloat() / safeDuration.toFloat()).coerceIn(0f, 1f)
    val deltaSec = ((seekPreviewMs - currentPosMs) / 1000L)
    val deltaLabel = when {
        deltaSec > 0L -> "+${NeliWatchProgressManager.formatTimeMs(deltaSec * 1000L)}"
        deltaSec < 0L -> "-${NeliWatchProgressManager.formatTimeMs(-deltaSec * 1000L)}"
        else -> "0:00"
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("tv_player_timeline"),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Floating Seek Preview Card above the exact scrub thumb position when seeking OR focused on timeline
        if (isActive && durationMs > 0L) {
            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                val cardWidth = 224.dp
                val usableWidth = (maxWidth - cardWidth).coerceAtLeast(0.dp)
                val xOffset = usableWidth * playedFraction
                val context = LocalContext.current

                Column(
                    modifier = Modifier
                        .offset(x = xOffset)
                        .width(cardWidth)
                        .clip(RoundedCornerShape(12.dp))
                        .background(NeliBlackBlueDeep.copy(alpha = 0.94f))
                        .border(2.dp, NeliPinkOrangeBrush, RoundedCornerShape(12.dp))
                        .padding(8.dp)
                        .testTag("tv_seek_preview_card"),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(16f / 9f)
                            .clip(RoundedCornerShape(8.dp))
                            .background(NeliBlackBlueElevated)
                    ) {
                        if (previewImageUrl.isNotBlank()) {
                            AsyncImage(
                                model = ImageRequest.Builder(context)
                                    .data(previewImageUrl)
                                    .size(320, 180)
                                    .crossfade(false)
                                    .diskCachePolicy(CachePolicy.ENABLED)
                                    .build(),
                                contentDescription = "Seek Preview",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .background(Color(0xCC040712))
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = NeliWatchProgressManager.formatTimeMs(displayPos),
                                    color = Color.White,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Black
                                )
                                Text(
                                    text = if (isSeekingMode) deltaLabel else "SCRUB",
                                    color = NeliWarmOrange,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.ExtraBold
                                )
                            }
                        }
                    }

                    Text(
                        text = if (isSeekingMode) "◀ ▶ Scrub • OK Jump • Back Cancel" else "◀ ▶ Scrub Timeline • ▼ Controls",
                        color = Color(0xFFB7C4E0),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1
                    )
                }
            }
        }

        // Timestamp row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = NeliWatchProgressManager.formatTimeMs(displayPos),
                    color = if (isActive) NeliWarmOrange else Color.White,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.ExtraBold
                )
                if (isTimelineFocused) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(NeliPinkOrangeBrush)
                            .padding(horizontal = 8.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = "TIMELINE SELECTED • ◀ ▶ SEEK",
                            color = Color.White,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Black,
                            letterSpacing = 0.5.sp
                        )
                    }
                }
            }
            Text(
                text = if (durationMs > 0L) NeliWatchProgressManager.formatTimeMs(durationMs) else "--:--",
                color = Color(0xFFC5D0E8),
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold
            )
        }

        // Interactive YouTube-TV D-pad focusable progress track with buffered fill & glowing thumb
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (timelineFocusRequester != null) {
                        Modifier.focusRequester(timelineFocusRequester)
                    } else Modifier
                )
                .then(
                    if (downFocusRequester != null) {
                        Modifier.focusProperties { down = downFocusRequester }
                    } else Modifier
                )
                .onFocusChanged { state ->
                    val nowFocused = state.isFocused || state.hasFocus
                    if (nowFocused != isTimelineFocused) {
                        isTimelineFocused = nowFocused
                        onTimelineFocusChanged(nowFocused)
                    }
                }
                .focusable()
                .onKeyEvent { keyEvent ->
                    val native = keyEvent.nativeKeyEvent
                    val isDown = keyEvent.type == KeyEventType.KeyDown
                    val isUp = keyEvent.type == KeyEventType.KeyUp
                    when (keyEvent.key) {
                        Key.DirectionLeft -> {
                            if (isDown) onSeekStep(-1, native.repeatCount)
                            true
                        }
                        Key.DirectionRight -> {
                            if (isDown) onSeekStep(+1, native.repeatCount)
                            true
                        }
                        Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
                            if (isUp) onSeekConfirm()
                            true
                        }
                        else -> false
                    }
                }
                .clip(RoundedCornerShape(10.dp))
                .background(if (isTimelineFocused) Color(0x33FFFFFF) else Color.Transparent)
                .then(
                    if (isTimelineFocused) {
                        Modifier.border(1.5.dp, NeliPinkOrangeBrush, RoundedCornerShape(10.dp))
                    } else Modifier
                )
                .padding(horizontal = if (isTimelineFocused) 8.dp else 0.dp, vertical = 8.dp)
                .height(if (isActive) 22.dp else 16.dp)
                .testTag("tv_player_timeline_scrub_bar"),
            contentAlignment = Alignment.CenterStart
        ) {
            val trackHeight = if (isActive) 9.dp else 5.dp
            val thumbSize = if (isActive) 20.dp else 13.dp
            val thumbOffset = ((maxWidth - thumbSize).coerceAtLeast(0.dp)) * playedFraction

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(trackHeight)
                    .clip(CircleShape)
                    .background(Color(0x44FFFFFF))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(bufferedFraction)
                        .fillMaxHeight()
                        .background(Color(0x66FFFFFF))
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth(playedFraction)
                        .fillMaxHeight()
                        .background(NeliPinkOrangeBrush)
                )
            }

            Box(
                modifier = Modifier
                    .offset(x = thumbOffset)
                    .size(thumbSize)
                    .clip(CircleShape)
                    .background(Color.White)
                    .border(if (isActive) 3.dp else 2.dp, NeliPink, CircleShape)
            )
        }
    }
}

/**
 * Translucent Series Episode Side Panel over playing video.
 * Supports Season switching, episode thumbnails, watched badges, individual episode progress bars,
 * NOW PLAYING highlight, OK inline switch, and BACK focus restoration.
 */
@Composable
fun TvPlayerEpisodeSidePanel(
    seriesTitle: String,
    episodes: List<TvEpisodeEntry>,
    currentEpisodeIndex: Int,
    seriesPosterFallback: String,
    episodeProgressMap: Map<String, EpisodeProgressSnapshot>,
    onSelectEpisodeIndex: (Int) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    isLoadingEpisodes: Boolean = false
) {
    val context = LocalContext.current
    val seasons = remember(episodes) {
        episodes.map { it.seasonNumber.coerceAtLeast(1) }.distinct().sorted()
    }
    val activeSeasonDefault = episodes.getOrNull(currentEpisodeIndex)?.seasonNumber?.coerceAtLeast(1)
        ?: seasons.firstOrNull() ?: 1
    var selectedSeason by remember(episodes, currentEpisodeIndex) {
        mutableIntStateOf(activeSeasonDefault)
    }
    val visibleSeasonEpisodes = remember(episodes, selectedSeason) {
        episodes.mapIndexedNotNull { idx, ep ->
            if (ep.seasonNumber.coerceAtLeast(1) == selectedSeason) idx to ep else null
        }
    }
    val activeEpisodeFocus = remember { FocusRequester() }

    LaunchedEffect(selectedSeason, episodes.size) {
        if (episodes.isNotEmpty()) {
            runCatching { activeEpisodeFocus.requestFocus() }
        }
    }

    Column(
        modifier = modifier
            .width(430.dp)
            .fillMaxHeight()
            .background(
                Brush.horizontalGradient(
                    colors = listOf(
                        NeliBlackBlueDeep.copy(alpha = 0.90f),
                        NeliBlackBlueDeep.copy(alpha = 0.97f)
                    )
                )
            )
            .border(width = 1.dp, color = NeliBlackBlueBorder.copy(alpha = 0.75f))
            .padding(horizontal = 22.dp, vertical = 22.dp)
            .testTag("tv_player_episodes_panel"),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "EPISODES",
                    color = NeliWarmOrange,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 1.1.sp
                )
                Text(
                    text = seriesTitle,
                    color = Color.White,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            TvSidePanelClosePill(onClick = onClose, testTagName = "tv_episodes_panel_close")
        }

        // Season selector pills (when multi-season)
        if (seasons.size > 1) {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.testTag("tv_episodes_season_row")
            ) {
                items(seasons) { seasonNum ->
                    val isSel = seasonNum == selectedSeason
                    var focused by remember { mutableStateOf(false) }
                    val shape = RoundedCornerShape(50)
                    Box(
                        modifier = Modifier
                            .onFocusChanged { focused = it.isFocused || it.hasFocus }
                            .focusable()
                            .onKeyEvent { ev ->
                                if (ev.type == KeyEventType.KeyUp &&
                                    (ev.key == Key.DirectionCenter || ev.key == Key.Enter || ev.key == Key.NumPadEnter)
                                ) {
                                    selectedSeason = seasonNum
                                    true
                                } else false
                            }
                            .clip(shape)
                            .background(
                                when {
                                    focused -> Color.White
                                    isSel -> NeliPink
                                    else -> NeliBlackBlueElevated
                                }
                            )
                            .border(1.dp, if (focused) NeliWarmOrange else NeliBlackBlueBorder, shape)
                            .clickable { selectedSeason = seasonNum }
                            .padding(horizontal = 14.dp, vertical = 7.dp)
                            .testTag("tv_panel_season_$seasonNum")
                    ) {
                        Text(
                            text = "Season $seasonNum",
                            color = if (focused) NeliBlackBlueDeep else Color.White,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }

        // Episode list (or clean loading state while hydrating series episodes in background)
        if (visibleSeasonEpisodes.isEmpty()) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                if (isLoadingEpisodes) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        CircularProgressIndicator(
                            color = NeliWarmOrange,
                            strokeWidth = 3.dp,
                            modifier = Modifier.size(24.dp)
                        )
                        Text(
                            text = "Loading episodes...",
                            color = Color.White,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                } else {
                    Text(
                        text = "Single episode available for this title.",
                        color = Color(0xFFB7C4E0),
                        fontSize = 14.sp
                    )
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(bottom = 18.dp)
            ) {
                itemsIndexed(visibleSeasonEpisodes, key = { _, pair -> pair.second.id }) { rowPos, (globalIdx, ep) ->
                val isCurrent = globalIdx == currentEpisodeIndex
                val epProgress = episodeProgressMap[ep.id]
                var isFocused by remember { mutableStateOf(false) }
                val shape = RoundedCornerShape(12.dp)
                val shouldRequestFocus = isCurrent || (visibleSeasonEpisodes.none { it.first == currentEpisodeIndex } && rowPos == 0)

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(if (shouldRequestFocus) Modifier.focusRequester(activeEpisodeFocus) else Modifier)
                        .onFocusChanged { isFocused = it.isFocused || it.hasFocus }
                        .focusable()
                        .onKeyEvent { ev ->
                            if (ev.type == KeyEventType.KeyUp &&
                                (ev.key == Key.DirectionCenter || ev.key == Key.Enter || ev.key == Key.NumPadEnter)
                            ) {
                                onSelectEpisodeIndex(globalIdx)
                                true
                            } else false
                        }
                        .clip(shape)
                        .background(
                            when {
                                isFocused -> Color(0xFF1F2B4D)
                                isCurrent -> NeliBlackBlueElevated
                                else -> NeliBlackBlueSurface.copy(alpha = 0.72f)
                            }
                        )
                        .border(
                            width = if (isFocused) 2.dp else if (isCurrent) 1.5.dp else 1.dp,
                            color = when {
                                isFocused -> Color.White
                                isCurrent -> NeliPink
                                else -> NeliBlackBlueBorder.copy(alpha = 0.6f)
                            },
                            shape = shape
                        )
                        .clickable { onSelectEpisodeIndex(globalIdx) }
                        .padding(10.dp)
                        .testTag("tv_panel_episode_${ep.seasonNumber}_${ep.episodeNumber}"),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .width(126.dp)
                            .aspectRatio(16f / 9f)
                            .clip(RoundedCornerShape(8.dp))
                            .background(NeliBlackBlueElevated)
                    ) {
                        AsyncImage(
                            model = ImageRequest.Builder(context)
                                .data(ep.stillUrl.ifBlank { seriesPosterFallback })
                                .crossfade(true)
                                .diskCachePolicy(CachePolicy.ENABLED)
                                .build(),
                            contentDescription = ep.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                        if (isCurrent) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopStart)
                                    .padding(5.dp)
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(NeliPinkOrangeBrush)
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    text = "NOW",
                                    color = Color.White,
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Black
                                )
                            }
                        }
                        if (ep.runtimeMinutes > 0) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .padding(4.dp)
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(Color(0xDD040712))
                                    .padding(horizontal = 5.dp, vertical = 1.dp)
                            ) {
                                Text(
                                    text = "${ep.runtimeMinutes}m",
                                    color = Color.White,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                        if (epProgress != null && epProgress.progressPercent > 0) {
                            LinearProgressIndicator(
                                progress = { (epProgress.progressPercent / 100f).coerceIn(0.05f, 1f) },
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .fillMaxWidth()
                                    .height(3.dp),
                                color = NeliPink,
                                trackColor = Color(0x55FFFFFF)
                            )
                        }
                    }

                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "S${ep.seasonNumber} E${ep.episodeNumber}",
                                color = if (isCurrent) NeliWarmOrange else Color(0xFFAAB7D4),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                            if (epProgress?.completed == true) {
                                Icon(
                                    imageVector = Icons.Default.CheckCircle,
                                    contentDescription = "Watched",
                                    tint = Color(0xFF4ADE80),
                                    modifier = Modifier.size(13.dp)
                                )
                            }
                        }
                        Text(
                            text = ep.title,
                            color = Color.White,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
        }
    }
}

/**
 * Translucent Live TV Channel List Overlay for instant channel surfing with OK & BACK support.
 */
@Composable
fun TvPlayerLiveChannelListPanel(
    channels: List<LiveChannel>,
    currentChannelIndex: Int,
    onSelectChannelIndex: (Int) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val activeFocus = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        runCatching { activeFocus.requestFocus() }
    }

    Column(
        modifier = modifier
            .width(410.dp)
            .fillMaxHeight()
            .background(
                Brush.horizontalGradient(
                    colors = listOf(
                        NeliBlackBlueDeep.copy(alpha = 0.90f),
                        NeliBlackBlueDeep.copy(alpha = 0.97f)
                    )
                )
            )
            .border(1.dp, NeliBlackBlueBorder.copy(alpha = 0.75f))
            .padding(horizontal = 22.dp, vertical = 22.dp)
            .testTag("tv_player_live_channels_panel"),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = "LIVE TV CHANNELS",
                    color = NeliWarmOrange,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 1.1.sp
                )
                Text(
                    text = "${channels.size} channels available",
                    color = Color.White,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.ExtraBold
                )
            }
            TvSidePanelClosePill(onClick = onClose, testTagName = "tv_channels_panel_close")
        }

        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(bottom = 18.dp)
        ) {
            itemsIndexed(channels, key = { _, ch -> ch.id }) { idx, channel ->
                val isCurrent = idx == currentChannelIndex
                var isFocused by remember { mutableStateOf(false) }
                val shape = RoundedCornerShape(12.dp)

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(if (isCurrent) Modifier.focusRequester(activeFocus) else Modifier)
                        .onFocusChanged { isFocused = it.isFocused || it.hasFocus }
                        .focusable()
                        .onKeyEvent { ev ->
                            if (ev.type == KeyEventType.KeyUp &&
                                (ev.key == Key.DirectionCenter || ev.key == Key.Enter || ev.key == Key.NumPadEnter)
                            ) {
                                onSelectChannelIndex(idx)
                                true
                            } else false
                        }
                        .clip(shape)
                        .background(
                            when {
                                isFocused -> Color.White
                                isCurrent -> NeliBlackBlueElevated
                                else -> NeliBlackBlueSurface.copy(alpha = 0.72f)
                            }
                        )
                        .border(
                            width = if (isFocused) 2.dp else if (isCurrent) 1.5.dp else 1.dp,
                            color = when {
                                isFocused -> NeliPink
                                isCurrent -> NeliPink
                                else -> NeliBlackBlueBorder.copy(alpha = 0.6f)
                            },
                            shape = shape
                        )
                        .clickable { onSelectChannelIndex(idx) }
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                        .testTag("tv_panel_channel_${idx + 1}"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "${idx + 1}",
                        color = if (isFocused) NeliPink else NeliWarmOrange,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Black,
                        modifier = Modifier.width(30.dp)
                    )
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0xFF0E1730)),
                        contentAlignment = Alignment.Center
                    ) {
                        if (channel.thumbnailUrl.isNotBlank()) {
                            AsyncImage(
                                model = ImageRequest.Builder(context)
                                    .data(channel.thumbnailUrl)
                                    .crossfade(true)
                                    .diskCachePolicy(CachePolicy.ENABLED)
                                    .build(),
                                contentDescription = channel.name,
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.fillMaxSize().padding(4.dp)
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Default.LiveTv,
                                contentDescription = channel.name,
                                tint = Color.White,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = channel.name,
                            color = if (isFocused) NeliBlackBlueDeep else Color.White,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        val sub = channel.currentProgram.ifBlank { channel.categories.firstOrNull().orEmpty() }
                        if (sub.isNotBlank()) {
                            Text(
                                text = sub,
                                color = if (isFocused) Color(0xFF334155) else Color(0xFF9AA8C7),
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    if (isCurrent) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(5.dp))
                                .background(NeliLiveRed)
                                .padding(horizontal = 7.dp, vertical = 3.dp)
                        ) {
                            Text(
                                text = "LIVE",
                                color = Color.White,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Black
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Translucent Player Settings Side Panel:
 * Audio language (Media3 tracks + catalog language servers), Subtitles ON/OFF & language,
 * Video Quality, Playback Speed, Restart, and Fullscreen Aspect Ratio fit.
 */
@Composable
fun TvPlayerSettingsPanel(
    isLive: Boolean,
    isShortTv: Boolean,
    audioChoices: List<TvTrackChoice>,
    selectedAudioId: String,
    onSelectAudio: (TvTrackChoice) -> Unit,
    languageSources: List<TvLanguageSourceOption>,
    activeSourceIndex: Int,
    onSelectLanguageSource: (Int) -> Unit,
    subtitlesEnabled: Boolean,
    onToggleSubtitles: (Boolean) -> Unit,
    subtitleChoices: List<TvTrackChoice>,
    selectedSubtitleId: String,
    onSelectSubtitle: (TvTrackChoice) -> Unit,
    qualityChoices: List<TvTrackChoice>,
    selectedQualityId: String,
    onSelectQuality: (TvTrackChoice) -> Unit,
    playbackSpeed: Float,
    onSelectSpeed: (Float) -> Unit,
    aspectMode: TvPlayerAspectMode,
    onSelectAspectMode: (TvPlayerAspectMode) -> Unit,
    onRestartPlayback: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val firstFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        runCatching { firstFocus.requestFocus() }
    }

    Column(
        modifier = modifier
            .width(420.dp)
            .fillMaxHeight()
            .background(
                Brush.horizontalGradient(
                    colors = listOf(
                        NeliBlackBlueDeep.copy(alpha = 0.92f),
                        NeliBlackBlueDeep.copy(alpha = 0.98f)
                    )
                )
            )
            .border(1.dp, NeliBlackBlueBorder.copy(alpha = 0.8f))
            .padding(horizontal = 22.dp, vertical = 22.dp)
            .testTag("tv_player_settings_panel"),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = "PLAYER SETTINGS",
                    color = NeliWarmOrange,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 1.1.sp
                )
                Text(
                    text = "Audio, Quality & Playback",
                    color = Color.White,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.ExtraBold
                )
            }
            TvSidePanelClosePill(onClick = onClose, testTagName = "tv_settings_panel_close")
        }

        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            contentPadding = PaddingValues(bottom = 24.dp)
        ) {
            // Restart Action (non-Live)
            if (!isLive) {
                item(key = "set_restart") {
                    TvSettingsActionTile(
                        icon = Icons.Default.Replay,
                        title = "Restart from Beginning",
                        subtitle = "Jump back to 00:00",
                        onClick = {
                            onRestartPlayback()
                            onClose()
                        },
                        modifier = Modifier
                            .focusRequester(firstFocus)
                            .testTag("tv_settings_restart")
                    )
                }
            }

            // Catalog Audio Language Versions (e.g. English vs Swahili DJ versions)
            if (languageSources.size > 1) {
                item(key = "set_catalog_audio_versions") {
                    TvSettingsChipGroup(
                        icon = Icons.Default.GraphicEq,
                        title = "Audio Version",
                        items = languageSources.mapIndexed { idx, opt -> idx.toString() to opt.label },
                        selectedId = activeSourceIndex.toString(),
                        onSelect = { id -> id.toIntOrNull()?.let(onSelectLanguageSource) }
                    )
                }
            }

            // Media3 Embedded Audio Tracks
            if (audioChoices.isNotEmpty()) {
                item(key = "set_media3_audio") {
                    TvSettingsChipGroup(
                        icon = Icons.Default.GraphicEq,
                        title = "Audio Track",
                        items = audioChoices.map { it.id to it.label },
                        selectedId = selectedAudioId,
                        onSelect = { id -> audioChoices.firstOrNull { it.id == id }?.let(onSelectAudio) },
                        firstItemFocusRequester = if (isLive) firstFocus else null
                    )
                }
            }

            // Subtitles ON / OFF + Subtitle Language Tracks
            item(key = "set_subtitles") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    TvSettingsChipGroup(
                        icon = Icons.Default.Subtitles,
                        title = "Subtitles (CC)",
                        items = listOf("ON" to "On", "OFF" to "Off"),
                        selectedId = if (subtitlesEnabled) "ON" else "OFF",
                        onSelect = { onToggleSubtitles(it == "ON") },
                        firstItemFocusRequester = if (isLive && audioChoices.isEmpty()) firstFocus else null
                    )
                    if (subtitlesEnabled && subtitleChoices.isNotEmpty()) {
                        TvSettingsChipGroup(
                            icon = Icons.Default.Subtitles,
                            title = "Subtitle Language",
                            items = subtitleChoices.map { it.id to it.label },
                            selectedId = selectedSubtitleId,
                            onSelect = { id -> subtitleChoices.firstOrNull { it.id == id }?.let(onSelectSubtitle) }
                        )
                    }
                }
            }

            // Video Quality
            if (qualityChoices.isNotEmpty()) {
                item(key = "set_quality") {
                    TvSettingsChipGroup(
                        icon = Icons.Default.HighQuality,
                        title = "Video Quality",
                        items = qualityChoices.map { it.id to it.label },
                        selectedId = selectedQualityId,
                        onSelect = { id -> qualityChoices.firstOrNull { it.id == id }?.let(onSelectQuality) }
                    )
                }
            }

            // Playback Speed (non-Live)
            if (!isLive) {
                item(key = "set_speed") {
                    val speeds = listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f)
                    TvSettingsChipGroup(
                        icon = Icons.Default.Speed,
                        title = "Playback Speed",
                        items = speeds.map { it.toString() to "${it}x" },
                        selectedId = playbackSpeed.toString(),
                        onSelect = { id -> id.toFloatOrNull()?.let(onSelectSpeed) }
                    )
                }
            }

            // Aspect Ratio / Fullscreen Fit (disabled on Shorts 9:16 to preserve aspect integrity)
            if (!isShortTv) {
                item(key = "set_aspect") {
                    TvSettingsChipGroup(
                        icon = Icons.Default.AspectRatio,
                        title = "Screen Fit",
                        items = TvPlayerAspectMode.entries.map { it.name to it.label },
                        selectedId = aspectMode.name,
                        onSelect = { name ->
                            TvPlayerAspectMode.entries.firstOrNull { it.name == name }?.let(onSelectAspectMode)
                        }
                    )
                }
            }
        }
    }
}

/**
 * Next Episode Countdown Overlay (Play Next, Cancel, persisted Auto Next ON/OFF toggle).
 */
@Composable
fun TvNextEpisodeOverlay(
    nextEpisode: TvEpisodeEntry,
    fallbackImageUrl: String,
    countdownSec: Int,
    autoNextEnabled: Boolean,
    onPlayNext: () -> Unit,
    onCancel: () -> Unit,
    onToggleAutoNext: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val playNextFocus = remember { FocusRequester() }

    LaunchedEffect(nextEpisode.id) {
        runCatching { playNextFocus.requestFocus() }
    }

    Column(
        modifier = modifier
            .width(370.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(NeliBlackBlueDeep.copy(alpha = 0.95f))
            .border(2.dp, NeliPinkOrangeBrush, RoundedCornerShape(18.dp))
            .padding(18.dp)
            .testTag("tv_next_episode_overlay"),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = if (autoNextEnabled) "UP NEXT IN ${countdownSec}s" else "NEXT EPISODE",
                color = NeliWarmOrange,
                fontSize = 12.sp,
                fontWeight = FontWeight.Black,
                letterSpacing = 0.9.sp
            )
            Text(
                text = "S${nextEpisode.seasonNumber} E${nextEpisode.episodeNumber}",
                color = Color(0xFFC8D4EC),
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold
            )
        }

        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AsyncImage(
                model = ImageRequest.Builder(context)
                    .data(nextEpisode.stillUrl.ifBlank { fallbackImageUrl })
                    .crossfade(true)
                    .diskCachePolicy(CachePolicy.ENABLED)
                    .build(),
                contentDescription = nextEpisode.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .width(126.dp)
                    .aspectRatio(16f / 9f)
                    .clip(RoundedCornerShape(8.dp))
                    .background(NeliBlackBlueElevated)
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = nextEpisode.title,
                    color = Color.White,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (nextEpisode.runtimeMinutes > 0) {
                    Text(
                        text = "${nextEpisode.runtimeMinutes} min",
                        color = Color(0xFF9AA8C7),
                        fontSize = 12.sp
                    )
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .focusRequester(playNextFocus)
                    .tvButtonGrow(shape = RoundedCornerShape(50), focusScale = 1.06f, onClick = onPlayNext)
                    .clip(RoundedCornerShape(50))
                    .background(NeliPinkOrangeBrush)
                    .clickable(onClick = onPlayNext)
                    .padding(horizontal = 14.dp, vertical = 10.dp)
                    .testTag("tv_next_ep_play_now"),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.PlayArrow,
                    contentDescription = "Play Next",
                    tint = Color.White,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "Play Next",
                    color = Color.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.ExtraBold
                )
            }

            Box(
                modifier = Modifier
                    .tvButtonGrow(shape = RoundedCornerShape(50), focusScale = 1.06f, onClick = onCancel)
                    .clip(RoundedCornerShape(50))
                    .background(NeliBlackBlueElevated)
                    .border(1.dp, NeliBlackBlueBorder, RoundedCornerShape(50))
                    .clickable(onClick = onCancel)
                    .padding(horizontal = 16.dp, vertical = 10.dp)
                    .testTag("tv_next_ep_cancel"),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Cancel",
                    color = Color.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        // Auto Next Toggle Pill
        var toggleFocused by remember { mutableStateOf(false) }
        val toggleShape = RoundedCornerShape(10.dp)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .onFocusChanged { toggleFocused = it.isFocused || it.hasFocus }
                .focusable()
                .onKeyEvent { ev ->
                    if (ev.type == KeyEventType.KeyUp &&
                        (ev.key == Key.DirectionCenter || ev.key == Key.Enter || ev.key == Key.NumPadEnter)
                    ) {
                        onToggleAutoNext(!autoNextEnabled)
                        true
                    } else false
                }
                .clip(toggleShape)
                .background(if (toggleFocused) Color.White else NeliBlackBlueElevated.copy(alpha = 0.85f))
                .border(1.dp, if (toggleFocused) NeliPink else NeliBlackBlueBorder, toggleShape)
                .clickable { onToggleAutoNext(!autoNextEnabled) }
                .padding(horizontal = 14.dp, vertical = 9.dp)
                .testTag("tv_next_ep_auto_toggle"),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Auto Next Episode",
                color = if (toggleFocused) NeliBlackBlueDeep else Color(0xFFD6DFF4),
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = if (autoNextEnabled) "ON" else "OFF",
                color = if (autoNextEnabled) NeliPink else Color(0xFF94A3B8),
                fontSize = 12.sp,
                fontWeight = FontWeight.Black
            )
        }
    }
}

@Composable
private fun TvSidePanelClosePill(onClick: () -> Unit, testTagName: String) {
    var focused by remember { mutableStateOf(false) }
    Box(
        modifier = Modifier
            .size(38.dp)
            .onFocusChanged { focused = it.isFocused || it.hasFocus }
            .focusable()
            .onKeyEvent { ev ->
                if (ev.type == KeyEventType.KeyUp &&
                    (ev.key == Key.DirectionCenter || ev.key == Key.Enter || ev.key == Key.NumPadEnter)
                ) {
                    onClick()
                    true
                } else false
            }
            .clip(CircleShape)
            .background(if (focused) Color.White else NeliBlackBlueElevated)
            .border(1.dp, if (focused) NeliPink else NeliBlackBlueBorder, CircleShape)
            .clickable(onClick = onClick)
            .testTag(testTagName),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = Icons.Default.Close,
            contentDescription = "Close Panel",
            tint = if (focused) NeliBlackBlueDeep else Color.White,
            modifier = Modifier.size(18.dp)
        )
    }
}

@Composable
private fun TvSettingsActionTile(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(12.dp)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .onFocusChanged { focused = it.isFocused || it.hasFocus }
            .focusable()
            .onKeyEvent { ev ->
                if (ev.type == KeyEventType.KeyUp &&
                    (ev.key == Key.DirectionCenter || ev.key == Key.Enter || ev.key == Key.NumPadEnter)
                ) {
                    onClick()
                    true
                } else false
            }
            .clip(shape)
            .background(if (focused) Color.White else NeliBlackBlueElevated)
            .border(1.dp, if (focused) NeliPink else NeliBlackBlueBorder, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = title,
            tint = if (focused) NeliPink else NeliWarmOrange,
            modifier = Modifier.size(20.dp)
        )
        Column {
            Text(
                text = title,
                color = if (focused) NeliBlackBlueDeep else Color.White,
                fontSize = 14.sp,
                fontWeight = FontWeight.ExtraBold
            )
            Text(
                text = subtitle,
                color = if (focused) Color(0xFF475569) else Color(0xFF9AA8C7),
                fontSize = 12.sp
            )
        }
    }
}

@Composable
private fun TvSettingsChipGroup(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    items: List<Pair<String, String>>,
    selectedId: String,
    onSelect: (String) -> Unit,
    firstItemFocusRequester: FocusRequester? = null
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = title,
                tint = NeliWarmOrange,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = title,
                color = Color(0xFFDCE4F7),
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold
            )
        }

        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            itemsIndexed(items) { idx, (id, label) ->
                val isSelected = id == selectedId
                var focused by remember { mutableStateOf(false) }
                val shape = RoundedCornerShape(10.dp)

                Row(
                    modifier = Modifier
                        .then(if (idx == 0 && firstItemFocusRequester != null) Modifier.focusRequester(firstItemFocusRequester) else Modifier)
                        .onFocusChanged { focused = it.isFocused || it.hasFocus }
                        .focusable()
                        .onKeyEvent { ev ->
                            if (ev.type == KeyEventType.KeyUp &&
                                (ev.key == Key.DirectionCenter || ev.key == Key.Enter || ev.key == Key.NumPadEnter)
                            ) {
                                onSelect(id)
                                true
                            } else false
                        }
                        .clip(shape)
                        .background(
                            when {
                                focused -> Color.White
                                isSelected -> NeliPink
                                else -> NeliBlackBlueElevated
                            }
                        )
                        .border(
                            width = if (focused) 2.dp else 1.dp,
                            color = if (focused) NeliWarmOrange else NeliBlackBlueBorder,
                            shape = shape
                        )
                        .clickable { onSelect(id) }
                        .padding(horizontal = 14.dp, vertical = 9.dp)
                        .testTag("tv_setting_${title.lowercase().replace(" ", "_")}_$id"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (isSelected) {
                        Icon(
                            imageVector = Icons.Default.Check,
                            contentDescription = "Selected",
                            tint = if (focused) NeliPink else Color.White,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                    Text(
                        text = label,
                        color = if (focused) NeliBlackBlueDeep else Color.White,
                        fontSize = 13.sp,
                        fontWeight = if (isSelected || focused) FontWeight.ExtraBold else FontWeight.SemiBold
                    )
                }
            }
        }
    }
}
