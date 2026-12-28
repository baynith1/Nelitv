package com.example.ui.screens

import android.app.Activity
import android.content.Context
import android.content.pm.ActivityInfo
import android.database.Cursor
import android.net.Uri
import android.provider.OpenableColumns
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.example.ui.components.BrightnessVolumeGestureOverlay
import com.example.ui.components.DoubleTapZone
import com.example.ui.components.GestureControlFeedback
import com.example.ui.components.GestureControlType
import com.example.ui.components.PlayerGestureHelper
import com.example.ui.components.PlayerGestureTouchSurface
import com.example.ui.theme.NeliGenreCyan
import com.example.ui.theme.NeliLogoButtonBrush
import com.example.ui.tv.tvPlayerControlFocus
import kotlinx.coroutines.delay

/**
 * Dedicated Private Local/Offline Video Player for NeliPlay:
 * - Works 100% offline for phone videos picked via Android SAF or opened via Android "Open With -> NeliPlay".
 * - Auto-adapts to video orientation:
 *     * 16:9 / landscape videos -> fullscreen landscape orientation.
 *     * 9:16 / vertical videos -> fullscreen portrait orientation with vertical swipe browsing.
 * - Minimalist controls ONLY: Play/Pause + left/right vertical swipe Brightness & Volume gestures.
 * - Strictly private: NEVER records anything to Watch History or Continue Watching.
 */
@Composable
fun LocalOfflineVideoPlayerScreen(
    videoUris: List<Uri>,
    initialIndex: Int = 0,
    isTvDevice: Boolean = false,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (videoUris.isEmpty()) {
        LaunchedEffect(Unit) { onClose() }
        return
    }

    val context = LocalContext.current
    val activity = remember(context) { context as? Activity }
    var currentIndex by remember(videoUris, initialIndex) {
        mutableIntStateOf(initialIndex.coerceIn(0, (videoUris.size - 1).coerceAtLeast(0)))
    }
    val currentUri = videoUris[currentIndex.coerceIn(0, videoUris.lastIndex)]
    val currentDisplayName = remember(currentUri) {
        resolveLocalVideoDisplayName(context, currentUri)
    }

    var isVerticalVideo by remember(currentUri) { mutableStateOf(false) }
    var isPlaying by remember { mutableStateOf(true) }
    var isUserPaused by remember(currentUri) { mutableStateOf(false) }
    var lastToggleRealtimeMs by remember { mutableStateOf(0L) }
    var showControls by remember { mutableStateOf(true) }

    var brightnessLevel by remember {
        mutableFloatStateOf(
            PlayerGestureHelper.readInitialScreenBrightness(activity, context)
        )
    }
    var volumeLevel by remember {
        mutableFloatStateOf(PlayerGestureHelper.readCurrentAudioVolume(context, 0.7f))
    }
    var gestureFeedback by remember { mutableStateOf<GestureControlFeedback?>(null) }

    val exoPlayer = remember(context) {
        val extractorsFactory = androidx.media3.extractor.DefaultExtractorsFactory()
            .setConstantBitrateSeekingEnabled(true)
        val mediaSourceFactory = androidx.media3.exoplayer.source.DefaultMediaSourceFactory(context, extractorsFactory)
        val renderersFactory = com.example.player.SafeMedia3RenderersFactory(context)
        ExoPlayer.Builder(context, renderersFactory)
            .setMediaSourceFactory(mediaSourceFactory)
            .build()
            .apply {
                repeatMode = Player.REPEAT_MODE_ONE
                playWhenReady = true
            }
    }

    // Load active local URI cleanly without writing to any watch history store
    LaunchedEffect(currentUri) {
        isVerticalVideo = false
        exoPlayer.setMediaItem(MediaItem.fromUri(currentUri))
        exoPlayer.prepare()
        exoPlayer.playWhenReady = true
    }

    // Observe ExoPlayer playback state & video aspect ratio (16:9 vs 9:16)
    DisposableEffect(exoPlayer) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
            }

            override fun onVideoSizeChanged(videoSize: VideoSize) {
                if (videoSize.width > 0 && videoSize.height > 0) {
                    isVerticalVideo = videoSize.height > videoSize.width
                }
            }
        }
        exoPlayer.addListener(listener)
        onDispose {
            exoPlayer.removeListener(listener)
            exoPlayer.release()
        }
    }

    // Apply orientation dynamically: 9:16 -> Portrait on mobile; 16:9 -> Sensor Landscape on mobile
    DisposableEffect(isVerticalVideo, isTvDevice) {
        if (activity != null && !isTvDevice) {
            try {
                activity.requestedOrientation = if (isVerticalVideo) {
                    ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                } else {
                    ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                }
            } catch (_: Exception) {
            }
        }
        if (activity != null) {
            try {
                WindowCompat.getInsetsController(activity.window, activity.window.decorView).apply {
                    systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                    hide(WindowInsetsCompat.Type.statusBars() or WindowInsetsCompat.Type.navigationBars())
                }
            } catch (_: Exception) {
            }
        }
        onDispose {}
    }

    // Restore browse orientation cleanly on close
    DisposableEffect(Unit) {
        onDispose {
            if (activity != null && !activity.isFinishing && !activity.isDestroyed) {
                try {
                    val isTablet = context.resources.configuration.smallestScreenWidthDp >= 600
                    activity.requestedOrientation = when {
                        isTvDevice -> ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
                        isTablet -> ActivityInfo.SCREEN_ORIENTATION_FULL_SENSOR
                        else -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                    }
                } catch (_: Exception) {
                }
            }
        }
    }

    // Auto-hide minimalist Play/Pause overlay after 3 seconds while playing
    LaunchedEffect(showControls, isPlaying, currentIndex) {
        if (showControls && isPlaying) {
            delay(3_000L)
            showControls = false
        }
    }

    // Auto-hide brightness/volume HUD shortly after drag ends
    LaunchedEffect(gestureFeedback?.triggerToken, gestureFeedback?.isDragging) {
        val current = gestureFeedback
        if (current != null && !current.isDragging) {
            delay(1_100L)
            gestureFeedback = null
        }
    }

    val goToPreviousVideo: () -> Unit = {
        if (videoUris.size > 1) {
            currentIndex = if (currentIndex > 0) currentIndex - 1 else videoUris.lastIndex
            showControls = true
        }
    }
    val goToNextVideo: () -> Unit = {
        if (videoUris.size > 1) {
            currentIndex = (currentIndex + 1) % videoUris.size
            showControls = true
        }
    }
    val togglePlayPause: () -> Unit = {
        val now = android.os.SystemClock.elapsedRealtime()
        if (now - lastToggleRealtimeMs >= 250L) {
            lastToggleRealtimeMs = now
            if (exoPlayer.isPlaying || exoPlayer.playWhenReady) {
                isUserPaused = true
                exoPlayer.playWhenReady = false
                exoPlayer.pause()
                isPlaying = false
            } else {
                isUserPaused = false
                exoPlayer.playWhenReady = true
                exoPlayer.play()
                isPlaying = true
            }
            showControls = true
        }
    }

    BackHandler(enabled = true) {
        onClose()
    }

    val cutoutTop = WindowInsets.displayCutout.asPaddingValues().calculateTopPadding()
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val safeTop = if (isTvDevice) 14.dp else maxOf(cutoutTop, statusTop, 12.dp) + 8.dp

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
            .onPreviewKeyEvent { keyEvent ->
                if (keyEvent.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (keyEvent.key) {
                    Key.DirectionCenter, Key.Enter, Key.Spacebar, Key.MediaPlayPause -> {
                        togglePlayPause()
                        true
                    }
                    Key.DirectionUp, Key.DirectionLeft, Key.MediaPrevious -> {
                        if (videoUris.size > 1) {
                            goToPreviousVideo()
                            true
                        } else false
                    }
                    Key.DirectionDown, Key.DirectionRight, Key.MediaNext -> {
                        if (videoUris.size > 1) {
                            goToNextVideo()
                            true
                        } else false
                    }
                    else -> false
                }
            }
            .testTag("local_offline_video_player")
    ) {
        // Fullscreen ExoPlayer Video Surface
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    player = exoPlayer
                    useController = false
                    resizeMode = if (isVerticalVideo && !isTvDevice) {
                        AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                    } else {
                        AspectRatioFrameLayout.RESIZE_MODE_FIT
                    }
                    layoutParams = FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                    keepScreenOn = true
                }
            },
            update = { view ->
                if (view.player !== exoPlayer) {
                    view.player = exoPlayer
                }
                view.resizeMode = if (isVerticalVideo && !isTvDevice) {
                    AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                } else {
                    AspectRatioFrameLayout.RESIZE_MODE_FIT
                }
            },
            modifier = Modifier.fillMaxSize()
        )

        // Left/Right vertical swipe for Brightness & Volume (uses fixed rememberUpdatedState touch surface)
        PlayerGestureTouchSurface(
            isLiveBroadcast = false,
            activeSeekFeedback = null,
            onSingleTapToggleControls = { showControls = !showControls },
            onDoubleTapSeek = { zone, _, _ ->
                when (zone) {
                    DoubleTapZone.LEFT_REWIND -> if (videoUris.size > 1) goToPreviousVideo()
                    DoubleTapZone.RIGHT_FORWARD -> if (videoUris.size > 1) goToNextVideo()
                    DoubleTapZone.CENTER_TOGGLE -> togglePlayPause()
                }
            },
            onVerticalGestureStart = { type ->
                when (type) {
                    GestureControlType.BRIGHTNESS -> {
                        brightnessLevel = PlayerGestureHelper.readInitialScreenBrightness(activity, context)
                        gestureFeedback = GestureControlFeedback(
                            type = GestureControlType.BRIGHTNESS,
                            level = brightnessLevel,
                            isDragging = true
                        )
                    }
                    GestureControlType.VOLUME -> {
                        volumeLevel = PlayerGestureHelper.readCurrentAudioVolume(context, volumeLevel)
                        gestureFeedback = GestureControlFeedback(
                            type = GestureControlType.VOLUME,
                            level = volumeLevel,
                            isDragging = true
                        )
                    }
                }
            },
            onVerticalGestureDelta = { type, dragDeltaPx, containerHeightPx ->
                when (type) {
                    GestureControlType.BRIGHTNESS -> {
                        val updated = PlayerGestureHelper.computeUpdatedGestureLevel(
                            currentLevel = brightnessLevel,
                            verticalDragDeltaPx = dragDeltaPx,
                            containerHeightPx = containerHeightPx
                        )
                        brightnessLevel = updated
                        PlayerGestureHelper.applyWindowBrightness(activity, updated)
                        gestureFeedback = GestureControlFeedback(
                            type = GestureControlType.BRIGHTNESS,
                            level = updated,
                            isDragging = true
                        )
                    }
                    GestureControlType.VOLUME -> {
                        val updated = PlayerGestureHelper.computeUpdatedGestureLevel(
                            currentLevel = volumeLevel,
                            verticalDragDeltaPx = dragDeltaPx,
                            containerHeightPx = containerHeightPx
                        )
                        volumeLevel = updated
                        PlayerGestureHelper.applyDeviceMusicVolume(context, updated)
                        exoPlayer.volume = if (updated <= 0.01f) 0f else 1f
                        gestureFeedback = GestureControlFeedback(
                            type = GestureControlType.VOLUME,
                            level = updated,
                            isDragging = true
                        )
                    }
                }
            },
            onVerticalGestureEnd = {
                gestureFeedback = gestureFeedback?.copy(
                    isDragging = false,
                    triggerToken = System.nanoTime()
                )
            },
            modifier = Modifier
                .fillMaxSize()
                // Horizontal swipe to switch between selected local videos (works in both 16:9 & 9:16)
                .then(
                    if (videoUris.size > 1) {
                        Modifier.pointerInput(videoUris.size, currentIndex) {
                            var totalDragX = 0f
                            detectHorizontalDragGestures(
                                onDragStart = { totalDragX = 0f },
                                onHorizontalDrag = { _, dragAmount -> totalDragX += dragAmount },
                                onDragEnd = {
                                    if (totalDragX <= -120f) {
                                        goToNextVideo()
                                    } else if (totalDragX >= 120f) {
                                        goToPreviousVideo()
                                    }
                                    totalDragX = 0f
                                }
                            )
                        }
                    } else Modifier
                )
        )

        // Center swipe strip for 9:16 vertical scrolling between multiple local videos (leaves left/right edges free for Brightness & Volume)
        if (isVerticalVideo && videoUris.size > 1) {
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .fillMaxWidth(0.36f)
                    .fillMaxSize()
                    .pointerInput(videoUris.size, currentIndex) {
                        var totalDragY = 0f
                        detectVerticalDragGestures(
                            onDragStart = { totalDragY = 0f },
                            onVerticalDrag = { _, dragAmount -> totalDragY += dragAmount },
                            onDragEnd = {
                                if (totalDragY <= -110f) {
                                    goToNextVideo()
                                } else if (totalDragY >= 110f) {
                                    goToPreviousVideo()
                                }
                                totalDragY = 0f
                            }
                        )
                    }
            )
        }

        // Brightness / Volume HUD overlay
        BrightnessVolumeGestureOverlay(
            feedback = gestureFeedback,
            modifier = Modifier.fillMaxSize()
        )

        // Minimalist Controls Overlay: Back + Title + Play/Pause (+ Prev/Next if multiple local videos selected)
        AnimatedVisibility(
            visible = showControls,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color.Black.copy(alpha = 0.65f),
                                Color.Transparent,
                                Color.Transparent,
                                Color.Black.copy(alpha = 0.55f)
                            )
                        )
                    )
            ) {
                // Top Bar: Back + File Name + Offline Private Badge
                Row(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .fillMaxWidth()
                        .padding(top = safeTop, start = 14.dp, end = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    IconButton(
                        onClick = onClose,
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.55f))
                            .tvPlayerControlFocus(shape = CircleShape, focusScale = 1.15f)
                            .testTag("local_player_back_btn")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Close local player",
                            tint = Color.White,
                            modifier = Modifier.size(22.dp)
                        )
                    }

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = currentDisplayName,
                            color = Color.White,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = buildString {
                                append(if (isVerticalVideo) "9:16 Local Video" else "Local Video")
                                if (videoUris.size > 1) {
                                    append(" • ${currentIndex + 1} / ${videoUris.size}")
                                }
                                append(" • Private")
                            },
                            color = NeliGenreCyan,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1
                        )
                    }
                }

                // Center Play / Pause (+ Prev/Next when browsing multiple local videos)
                Row(
                    modifier = Modifier.align(Alignment.Center),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(26.dp)
                ) {
                    if (videoUris.size > 1) {
                        Box(
                            modifier = Modifier
                                .size(50.dp)
                                .clip(CircleShape)
                                .background(Color.Black.copy(alpha = 0.58f))
                                .border(1.dp, Color.White.copy(alpha = 0.25f), CircleShape)
                                .tvPlayerControlFocus(shape = CircleShape, focusScale = 1.16f)
                                .clickable { goToPreviousVideo() }
                                .testTag("local_player_prev_btn"),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.SkipPrevious,
                                contentDescription = "Previous local video",
                                tint = Color.White,
                                modifier = Modifier.size(28.dp)
                            )
                        }
                    }

                    Box(
                        modifier = Modifier
                            .size(68.dp)
                            .clip(CircleShape)
                            .background(NeliLogoButtonBrush)
                            .border(1.5.dp, Color.White.copy(alpha = 0.5f), CircleShape)
                            .tvPlayerControlFocus(shape = CircleShape, focusScale = 1.16f)
                            .clickable { togglePlayPause() }
                            .testTag("local_player_play_pause_btn"),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                            contentDescription = if (isPlaying) "Pause" else "Play",
                            tint = Color.White,
                            modifier = Modifier.size(38.dp)
                        )
                    }

                    if (videoUris.size > 1) {
                        Box(
                            modifier = Modifier
                                .size(50.dp)
                                .clip(CircleShape)
                                .background(Color.Black.copy(alpha = 0.58f))
                                .border(1.dp, Color.White.copy(alpha = 0.25f), CircleShape)
                                .tvPlayerControlFocus(shape = CircleShape, focusScale = 1.16f)
                                .clickable { goToNextVideo() }
                                .testTag("local_player_next_btn"),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.SkipNext,
                                contentDescription = "Next local video",
                                tint = Color.White,
                                modifier = Modifier.size(28.dp)
                            )
                        }
                    }
                }

                // Bottom Gesture Hint
                Text(
                    text = if (videoUris.size > 1) {
                        "Left: Brightness  •  Right: Volume  •  Swipe to switch videos"
                    } else {
                        "Left side: Brightness  •  Right side: Volume"
                    },
                    color = Color.White.copy(alpha = 0.72f),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 24.dp, start = 16.dp, end = 16.dp)
                        .clip(RoundedCornerShape(50))
                        .background(Color.Black.copy(alpha = 0.45f))
                        .padding(horizontal = 14.dp, vertical = 6.dp)
                )
            }
        }
    }
}

private fun resolveLocalVideoDisplayName(context: Context, uri: Uri): String {
    if (uri.scheme.equals("content", ignoreCase = true)) {
        runCatching {
            val cursor: Cursor? = context.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME),
                null,
                null,
                null
            )
            cursor?.use {
                if (it.moveToFirst()) {
                    val idx = it.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) {
                        val name = it.getString(idx)?.trim().orEmpty()
                        if (name.isNotBlank()) return name.substringBeforeLast('.')
                    }
                }
            }
        }
    }
    return uri.lastPathSegment
        ?.substringAfterLast('/')
        ?.substringBeforeLast('.')
        ?.takeIf { it.isNotBlank() }
        ?: "Local Video"
}
