package com.example.ui.tv

import android.view.KeyEvent
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.example.player.LivePlayerController
import com.example.ui.theme.NeliGenreCyan
import kotlinx.coroutines.delay

/**
 * Dedicated Android TV Player Page (Media3 ExoPlayer):
 * - Uses AspectRatioFrameLayout.RESIZE_MODE_FIT so 9:16 vertical shorts center cleanly with pillarboxes.
 * - Automatic server failover across `target.fallbackUrls` if the primary server fails.
 * - Applies 05:30 Swahili DJ intro skip STRICTLY when `target.shouldAutoSkipSwahiliIntro == true` (never English/other).
 * - Full D-Pad transport: Center/Enter/Media Play-Pause toggles playback, Left/Right seek ±10s, Back exits.
 * - Strictly 0 ads on Android TV.
 */
@OptIn(UnstableApi::class)
@Composable
fun NeliTvPlayerPage(
    target: TvPlayableTarget,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val orderedUrls = remember(target.streamUrl, target.fallbackUrls) {
        (listOf(target.streamUrl) + target.fallbackUrls)
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .distinct()
    }
    var activeUrlIndex by remember(target.id, target.streamUrl) { mutableIntStateOf(0) }
    val activeStreamUrl = orderedUrls.getOrElse(activeUrlIndex) { target.streamUrl }

    var showOverlay by remember { mutableStateOf(true) }
    var isPlaying by remember { mutableStateOf(true) }
    var lastInteractionMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var statusNotice by remember(target.id, activeStreamUrl) {
        mutableStateOf(
            if (target.shouldAutoSkipSwahiliIntro) "Swahili Intro Skipped • Starting at 05:30" else ""
        )
    }

    val exoPlayer = remember(target.id, activeStreamUrl) {
        val renderersFactory = com.example.player.SafeMedia3RenderersFactory(context)
        val httpFactory = DefaultHttpDataSource.Factory()
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(10_000)
            .setReadTimeoutMs(15_000)
            .setUserAgent("Mozilla/5.0 (Linux; Android 14; Android TV) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36")
        val mediaSourceFactory = DefaultMediaSourceFactory(DefaultDataSource.Factory(context, httpFactory))
        ExoPlayer.Builder(context, renderersFactory)
            .setMediaSourceFactory(mediaSourceFactory)
            .build()
            .apply {
                setMediaItem(MediaItem.fromUri(activeStreamUrl))
                playWhenReady = true
                prepare()
            }
    }

    DisposableEffect(exoPlayer, target.shouldAutoSkipSwahiliIntro, activeUrlIndex, orderedUrls) {
        var appliedSwahiliSkip = false
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_READY &&
                    target.shouldAutoSkipSwahiliIntro &&
                    !appliedSwahiliSkip &&
                    !target.isLive
                ) {
                    appliedSwahiliSkip = true
                    val dur = exoPlayer.duration
                    val skipMs = LivePlayerController.SWAHILI_MOVIE_INTRO_SKIP_MS
                    if (exoPlayer.isCurrentMediaItemSeekable &&
                        (dur == C.TIME_UNSET || dur > skipMs + 10_000L) &&
                        exoPlayer.currentPosition < skipMs - 3_000L
                    ) {
                        exoPlayer.seekTo(skipMs)
                    }
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                if (activeUrlIndex + 1 < orderedUrls.size) {
                    statusNotice = "Switching to backup server..."
                    activeUrlIndex += 1
                } else {
                    statusNotice = "Unable to play this stream right now."
                    showOverlay = true
                }
            }
        }
        exoPlayer.addListener(listener)
        onDispose {
            runCatching {
                exoPlayer.removeListener(listener)
                exoPlayer.release()
            }
        }
    }

    LaunchedEffect(lastInteractionMs, showOverlay) {
        if (showOverlay) {
            delay(4_500L)
            showOverlay = false
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
            .focusable()
            .onPreviewKeyEvent { keyEvent ->
                if (keyEvent.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                lastInteractionMs = System.currentTimeMillis()
                showOverlay = true
                when (keyEvent.nativeKeyEvent.keyCode) {
                    KeyEvent.KEYCODE_DPAD_CENTER,
                    KeyEvent.KEYCODE_ENTER,
                    KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> {
                        if (exoPlayer.isPlaying) {
                            exoPlayer.pause()
                            isPlaying = false
                        } else {
                            exoPlayer.play()
                            isPlaying = true
                        }
                        true
                    }
                    KeyEvent.KEYCODE_DPAD_RIGHT,
                    KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> {
                        if (!target.isLive) {
                            exoPlayer.seekTo((exoPlayer.currentPosition + 10_000L).coerceAtMost(exoPlayer.duration.coerceAtLeast(0L)))
                        }
                        true
                    }
                    KeyEvent.KEYCODE_DPAD_LEFT,
                    KeyEvent.KEYCODE_MEDIA_REWIND -> {
                        if (!target.isLive) {
                            exoPlayer.seekTo((exoPlayer.currentPosition - 10_000L).coerceAtLeast(0L))
                        }
                        true
                    }
                    KeyEvent.KEYCODE_BACK -> {
                        onBack()
                        true
                    }
                    else -> false
                }
            }
            .testTag("tv_player_page")
    ) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                PlayerView(ctx).apply {
                    player = exoPlayer
                    useController = false
                    resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                    setBackgroundColor(android.graphics.Color.BLACK)
                }
            },
            update = { view ->
                view.player = exoPlayer
                view.resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
            }
        )

        AnimatedVisibility(
            visible = showOverlay,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color(0xAA000000), Color.Transparent, Color(0xCC000000))
                        )
                    )
                    .padding(40.dp)
            ) {
                Column(
                    modifier = Modifier.align(Alignment.TopStart),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = target.title,
                        color = Color.White,
                        fontSize = 26.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    if (target.subtitle.isNotBlank()) {
                        Text(
                            text = target.subtitle,
                            color = NeliGenreCyan,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    if (statusNotice.isNotBlank()) {
                        Text(
                            text = statusNotice,
                            color = Color(0xFFFDE047),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                Row(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color(0x99101420))
                        .padding(horizontal = 20.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (isPlaying) "Playing • OK to Pause" else "Paused • OK to Resume",
                        color = Color.White,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = if (target.isLive) "LIVE • Back to Exit" else "◀ -10s  •  +10s ▶  •  Back to Exit",
                        color = Color(0xFFCBD5E1),
                        fontSize = 13.sp
                    )
                }
            }
        }
    }
}
