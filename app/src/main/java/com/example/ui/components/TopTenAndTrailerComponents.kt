package com.example.ui.components

import android.annotation.SuppressLint
import android.view.ViewGroup
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.annotation.OptIn
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Theaters
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.example.data.MediaContentRepository
import com.example.data.TmdbRepository
import com.example.model.MediaContent
import com.example.ui.screens.NeliCinemaArtworkImage
import com.example.ui.theme.NeliGenreCyan
import com.example.ui.theme.NeliGold
import com.example.ui.theme.NeliLogoButtonBrush
import com.example.ui.theme.NeliMagenta
import com.example.ui.theme.NeliSurface
import com.example.ui.theme.NeliTextPrimary
import com.example.ui.theme.NeliTextSecondary
import com.example.ui.theme.NeliWarmOrange
import com.example.ui.theme.rememberNeliScreenProfile
import com.example.ui.tv.tvButtonGrow
import com.example.ui.tv.tvCardGrow
import com.example.ui.tv.tvGeminiFocusable
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Netflix-Style "TOP 10 TODAY" Ranked Carousel with oversized sculptural rank numerals (1..10)
 * tucked behind crisp 2:3 movie/series posters. Adapts seamlessly across Phone, Tablet, and Android TV.
 */
@Composable
fun NeliTopTenTodayRail(
    items: List<MediaContent>,
    countryName: String = "",
    isTvMode: Boolean = false,
    onMediaSelected: (MediaContent) -> Unit,
    modifier: Modifier = Modifier
) {
    if (items.isEmpty()) return
    val topTen = remember(items) { items.take(10) }
    val screenProfile = rememberNeliScreenProfile()
    val horizontalPad = if (isTvMode) 42.dp else 14.dp
    val posterWidth = when {
        isTvMode -> 150.dp
        screenProfile.isTablet -> 132.dp
        else -> 114.dp
    }
    val posterHeight = posterWidth * 1.48f
    val numeralSize = when {
        isTvMode -> 108.sp
        screenProfile.isTablet -> 92.sp
        else -> 82.sp
    }
    val numeralSlotWidth = when {
        isTvMode -> 56.dp
        screenProfile.isTablet -> 48.dp
        else -> 42.dp
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag(if (isTvMode) "tv_top_10_today_rail" else "home_top_10_today_rail"),
        verticalArrangement = Arrangement.spacedBy(if (isTvMode) 14.dp else 12.dp)
    ) {
        // Section Header with Signature Red/Magenta "TOP 10" Badge
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = horizontalPad),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(7.dp))
                    .background(com.example.ui.theme.NeliPinkOrangeBrush)
                    .padding(horizontal = 8.dp, vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.LocalFireDepartment,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(if (isTvMode) 15.dp else 13.dp)
                )
                Text(
                    text = "TOP 10",
                    color = Color.White,
                    fontSize = if (isTvMode) 12.sp else 10.5.sp,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 0.8.sp
                )
            }
            Text(
                text = if (countryName.isNotBlank()) "Top 10 in $countryName Today" else "Top 10 Today",
                color = NeliTextPrimary,
                fontSize = if (isTvMode) 22.sp else 18.sp,
                fontWeight = FontWeight.Black,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        LazyRow(
            contentPadding = PaddingValues(horizontal = horizontalPad),
            horizontalArrangement = Arrangement.spacedBy(if (isTvMode) 18.dp else 12.dp)
        ) {
            itemsIndexed(
                items = topTen,
                key = { idx, media -> "top10_${idx + 1}_${media.id}" }
            ) { index, media ->
                val rank = index + 1
                if (isTvMode) {
                    com.example.ui.tv.TvLandscapeMediaCard(
                        media = media,
                        rankBadge = rank,
                        cardWidth = 268.dp,
                        onClick = { onMediaSelected(media) },
                        modifier = Modifier.testTag("top_ten_card_${rank}_${media.id}")
                    )
                    return@itemsIndexed
                }
                val isPodium = rank <= 3
                val strokeColor = when (rank) {
                    1 -> com.example.ui.theme.NeliPink
                    2 -> NeliWarmOrange
                    3 -> com.example.ui.theme.NeliBlackBlueGlow
                    else -> Color(0xFFA9B9D8)
                }
                val posterUrl = MediaContentRepository.resolveMediaImageUrlForContent(media, isBackdrop = false)
                val backdropFallback = MediaContentRepository.resolveMediaImageUrlForContent(media, isBackdrop = true)

                Column(
                    modifier = Modifier
                        .width(posterWidth + numeralSlotWidth)
                        .testTag("top_ten_card_${rank}_${media.id}"),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(posterHeight),
                        contentAlignment = Alignment.BottomEnd
                    ) {
                        // Oversized Sculptural Outlined Rank Numeral (1..10)
                        val rankText = rank.toString()
                        val rankFontSize = if (rank == 10) (numeralSize.value * 0.82f).sp else numeralSize
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .offset(x = if (rank == 10) (-4).dp else 0.dp, y = 10.dp)
                        ) {
                            // Dark interior fill for crisp depth against OLED background
                            Text(
                                text = rankText,
                                style = TextStyle(
                                    fontSize = rankFontSize,
                                    fontWeight = FontWeight.Black,
                                    letterSpacing = if (rank == 10) (-6).sp else (-2).sp,
                                    brush = Brush.verticalGradient(
                                        colors = if (isPodium) {
                                            listOf(
                                                strokeColor.copy(alpha = 0.45f),
                                                Color(0xFF101932),
                                                Color(0xFF050814)
                                            )
                                        } else {
                                            listOf(
                                                Color(0xFF1A2746),
                                                Color(0xFF0E162B),
                                                Color(0xFF050814)
                                            )
                                        }
                                    )
                                ),
                                maxLines = 1,
                                softWrap = false
                            )
                            // Crisp Metallic/Neon Stroke Outline
                            Text(
                                text = rankText,
                                style = TextStyle(
                                    fontSize = rankFontSize,
                                    fontWeight = FontWeight.Black,
                                    letterSpacing = if (rank == 10) (-6).sp else (-2).sp,
                                    color = strokeColor,
                                    drawStyle = Stroke(
                                        width = if (isTvMode) 6.5f else 5.2f,
                                        join = StrokeJoin.Round
                                    )
                                ),
                                maxLines = 1,
                                softWrap = false
                            )
                        }

                        // 2:3 Cinema Poster Overlapping Right of the Numeral
                        val posterShape = RoundedCornerShape(if (isTvMode) 14.dp else 11.dp)
                        val focusModifier = if (isTvMode) {
                            Modifier.tvCardGrow(
                                shape = posterShape,
                                focusScale = 1.07f,
                                onClick = { onMediaSelected(media) }
                            )
                        } else {
                            Modifier.tvGeminiFocusable(
                                shape = posterShape,
                                onClick = { onMediaSelected(media) }
                            )
                        }
                        Box(
                            modifier = Modifier
                                .width(posterWidth)
                                .height(posterHeight)
                                .then(focusModifier)
                                .clip(posterShape)
                                .background(Color(0xFF151824))
                                .border(
                                    width = if (isPodium) 1.2.dp else 0.8.dp,
                                    color = if (isPodium) strokeColor.copy(alpha = 0.65f) else Color.White.copy(alpha = 0.14f),
                                    shape = posterShape
                                )
                                .clickable { onMediaSelected(media) }
                        ) {
                            NeliCinemaArtworkImage(
                                mediaId = media.id,
                                primaryUrl = posterUrl,
                                secondaryUrl = backdropFallback,
                                isBackdrop = false,
                                contentDescription = "#$rank ${media.cleanDisplayTitle}",
                                widthPx = if (isTvMode) 360 else 280,
                                heightPx = if (isTvMode) 540 else 420,
                                modifier = Modifier.fillMaxSize()
                            )

                            // Subtle bottom vignette for crisp badge readability
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .align(Alignment.BottomCenter)
                                    .background(
                                        Brush.verticalGradient(
                                            listOf(Color.Transparent, Color(0xCC06070B))
                                        )
                                    )
                            )

                            // Top-Right Rating or Swahili Badge
                            val badgeText = when {
                                media.hasSwahiliBadge -> "SWAHILI"
                                media.rating.isNotBlank() -> "★ ${media.rating.take(3)}"
                                media.releaseYear.isNotBlank() -> media.releaseYear.take(4)
                                else -> "HD"
                            }
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(6.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(
                                        if (media.hasSwahiliBadge) NeliMagenta.copy(alpha = 0.92f)
                                        else Color(0xCC0A0D16)
                                    )
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    text = badgeText,
                                    color = if (media.hasSwahiliBadge) Color.White else NeliGold,
                                    fontSize = 9.5.sp,
                                    fontWeight = FontWeight.Black,
                                    maxLines = 1
                                )
                            }

                            // Top-Left #1..#3 Podium Pill
                            if (isPodium) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopStart)
                                        .padding(6.dp)
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(strokeColor)
                                        .padding(horizontal = 5.dp, vertical = 1.5.dp)
                                ) {
                                    Text(
                                        text = "#$rank",
                                        color = if (rank == 1 || rank == 3) Color(0xFF0A0D16) else Color.White,
                                        fontSize = 9.sp,
                                        fontWeight = FontWeight.Black
                                    )
                                }
                            }
                        }
                    }

                    // Clean Title Aligned Beneath Poster
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = numeralSlotWidth),
                        verticalArrangement = Arrangement.spacedBy(1.dp)
                    ) {
                        Text(
                            text = media.cleanDisplayTitle,
                            color = NeliTextPrimary,
                            fontSize = if (isTvMode) 13.5.sp else 12.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        val meta = listOfNotNull(
                            media.releaseYear.take(4).takeIf { it.isNotBlank() },
                            media.primaryGenre.takeIf { it.isNotBlank() }
                        ).joinToString(" • ")
                        if (meta.isNotBlank()) {
                            Text(
                                text = meta,
                                color = NeliTextSecondary,
                                fontSize = if (isTvMode) 11.sp else 10.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}

private sealed interface TrailerPreviewMode {
    data object Loading : TrailerPreviewMode
    data class YoutubeTrailer(val videoKey: String) : TrailerPreviewMode
    data class StreamHighlight(val streamUrl: String) : TrailerPreviewMode
    data object StaticBackdrop : TrailerPreviewMode
}

/**
 * In-App Cinema Trailer & Instant Preview Modal:
 * 1. Automatically fetches the official TMDB YouTube Trailer key for the title.
 * 2. If no TMDB trailer exists (e.g. regional/Swahili titles), seamlessly plays an inline muted/unmuted
 *    stream highlight preview via ExoPlayer so every playable title has a real video preview.
 * 3. Includes 48.dp-accessible Close, Mute, "Watch Now", and "More Info" actions for Phone, Tablet, and TV.
 */
@OptIn(UnstableApi::class)
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun NeliTrailerPreviewDialog(
    media: MediaContent,
    isTvMode: Boolean = false,
    showMoreInfoButton: Boolean = true,
    onWatchNow: (MediaContent) -> Unit,
    onOpenDetails: (MediaContent) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var previewMode by remember(media.id) { mutableStateOf<TrailerPreviewMode>(TrailerPreviewMode.Loading) }
    var isPreviewMuted by remember(media.id) { mutableStateOf(false) }

    LaunchedEffect(media.id) {
        previewMode = TrailerPreviewMode.Loading
        val ytKey = withTimeoutOrNull(3_200L) {
            TmdbRepository.fetchTrailerYoutubeKey(media)
        }
        val previewStreamUrl = media.streamUrl.trim().ifBlank {
            media.playbackSources.firstOrNull { it.isDirectPlayable && it.streamUrl.isNotBlank() }?.streamUrl?.trim().orEmpty()
        }
        previewMode = when {
            !ytKey.isNullOrBlank() -> TrailerPreviewMode.YoutubeTrailer(ytKey)
            media.hasPlayableStream && previewStreamUrl.isNotBlank() ->
                TrailerPreviewMode.StreamHighlight(previewStreamUrl)
            else -> TrailerPreviewMode.StaticBackdrop
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            dismissOnBackPress = true,
            dismissOnClickOutside = true,
            usePlatformDefaultWidth = false
        )
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xC804060D))
                .clickable(onClick = onDismiss)
                .padding(horizontal = if (isTvMode) 48.dp else 14.dp, vertical = 20.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = if (isTvMode) 760.dp else 560.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .background(NeliSurface)
                    .border(1.2.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(22.dp))
                    .clickable(enabled = false) {}
                    .testTag("trailer_preview_dialog")
            ) {
                // Header Strip: Preview Badge + Title + 48.dp Close Button
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(
                                    if (previewMode is TrailerPreviewMode.StreamHighlight) NeliGenreCyan.copy(alpha = 0.22f)
                                    else NeliMagenta.copy(alpha = 0.24f)
                                )
                                .border(
                                    0.8.dp,
                                    if (previewMode is TrailerPreviewMode.StreamHighlight) NeliGenreCyan else NeliMagenta,
                                    RoundedCornerShape(6.dp)
                                )
                                .padding(horizontal = 7.dp, vertical = 3.dp)
                        ) {
                            Text(
                                text = when (previewMode) {
                                    is TrailerPreviewMode.YoutubeTrailer -> "OFFICIAL TRAILER"
                                    is TrailerPreviewMode.StreamHighlight -> "LIVE PREVIEW"
                                    is TrailerPreviewMode.Loading -> "LOADING"
                                    is TrailerPreviewMode.StaticBackdrop -> "PREVIEW"
                                },
                                color = if (previewMode is TrailerPreviewMode.StreamHighlight) NeliGenreCyan else Color(0xFFFF9EC9),
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.Black,
                                letterSpacing = 0.7.sp
                            )
                        }
                        Text(
                            text = media.cleanDisplayTitle,
                            color = Color.White,
                            fontSize = if (isTvMode) 18.sp else 15.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .then(
                                if (isTvMode) Modifier.tvButtonGrow(shape = CircleShape, onClick = onDismiss)
                                else Modifier
                            )
                            .testTag("trailer_preview_close_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Close trailer preview",
                            tint = Color.White,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }

                // 16:9 Video / Trailer Stage
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(16f / 9f)
                        .background(Color.Black),
                    contentAlignment = Alignment.Center
                ) {
                    when (val mode = previewMode) {
                        is TrailerPreviewMode.Loading -> {
                            NeliCinemaArtworkImage(
                                mediaId = media.id,
                                primaryUrl = MediaContentRepository.resolveMediaImageUrlForContent(media, isBackdrop = true),
                                secondaryUrl = MediaContentRepository.resolveMediaImageUrlForContent(media, isBackdrop = false),
                                isBackdrop = true,
                                contentDescription = media.cleanDisplayTitle,
                                modifier = Modifier.fillMaxSize()
                            )
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(Color(0x9906070B))
                            )
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                CircularProgressIndicator(
                                    color = NeliMagenta,
                                    strokeWidth = 3.dp,
                                    modifier = Modifier.size(34.dp)
                                )
                                Text(
                                    text = "Fetching Official Trailer...",
                                    color = Color.White,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }

                        is TrailerPreviewMode.YoutubeTrailer -> {
                            val embedUrl = "https://www.youtube-nocookie.com/embed/${mode.videoKey}?autoplay=1&playsinline=1&rel=0&modestbranding=1"
                            var webViewRef by remember(mode.videoKey) { mutableStateOf<WebView?>(null) }
                            var trailerRendererCrashed by remember(mode.videoKey) { mutableStateOf(false) }
                            DisposableEffect(mode.videoKey) {
                                onDispose {
                                    runCatching {
                                        webViewRef?.let { wv ->
                                            wv.webChromeClient = null
                                            wv.webViewClient = WebViewClient()
                                            wv.stopLoading()
                                            wv.onPause()
                                            wv.loadUrl("about:blank")
                                            (wv.parent as? ViewGroup)?.removeView(wv)
                                            wv.removeAllViews()
                                            wv.destroy()
                                        }
                                    }
                                    webViewRef = null
                                }
                            }
                            if (!trailerRendererCrashed) {
                                AndroidView(
                                    factory = { ctx ->
                                        val suppressBrokenWidevineHal = com.example.player.SafeMedia3RenderersFactory.hasBrokenDrmHal()
                                        WebView(ctx).apply {
                                            layoutParams = ViewGroup.LayoutParams(
                                                ViewGroup.LayoutParams.MATCH_PARENT,
                                                ViewGroup.LayoutParams.MATCH_PARENT
                                            )
                                            setInitialScale(0)
                                            setBackgroundColor(android.graphics.Color.BLACK)
                                            settings.javaScriptEnabled = true
                                            settings.domStorageEnabled = true
                                            settings.mediaPlaybackRequiresUserGesture = false
                                            settings.loadWithOverviewMode = false
                                            settings.useWideViewPort = true
                                            settings.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                                            val capturedUserAgent = settings.userAgentString.orEmpty()
                                            webChromeClient = object : WebChromeClient() {
                                                override fun onPermissionRequest(request: android.webkit.PermissionRequest?) {
                                                    if (request == null) return
                                                    if (suppressBrokenWidevineHal) {
                                                        val allowed = request.resources.filter {
                                                            it != android.webkit.PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID
                                                        }.toTypedArray()
                                                        if (allowed.isNotEmpty()) request.grant(allowed) else request.deny()
                                                    } else {
                                                        super.onPermissionRequest(request)
                                                    }
                                                }
                                            }
                                            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                                                setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, false)
                                            }
                                            webViewClient = object : WebViewClient() {
                                                override fun onRenderProcessGone(
                                                    view: WebView?,
                                                    detail: android.webkit.RenderProcessGoneDetail?
                                                ): Boolean {
                                                    webViewRef = null
                                                    trailerRendererCrashed = true
                                                    runCatching {
                                                        view?.let { wv ->
                                                            wv.webChromeClient = null
                                                            wv.webViewClient = WebViewClient()
                                                            (wv.parent as? ViewGroup)?.removeView(wv)
                                                            wv.post { runCatching { wv.removeAllViews(); wv.destroy() } }
                                                        }
                                                    }
                                                    return true
                                                }

                                                override fun shouldInterceptRequest(
                                                    view: WebView?,
                                                    request: android.webkit.WebResourceRequest?
                                                ): android.webkit.WebResourceResponse? {
                                                    if (suppressBrokenWidevineHal) {
                                                        val patched = com.example.ui.screens.interceptHtmlWithEmulatorWidevineGuard(
                                                            request = request,
                                                            userAgent = capturedUserAgent
                                                        )
                                                        if (patched != null) return patched
                                                    }
                                                    return super.shouldInterceptRequest(view, request)
                                                }

                                                override fun onPageStarted(view: WebView?, url: String?, favicon: android.graphics.Bitmap?) {
                                                    super.onPageStarted(view, url, favicon)
                                                    if (suppressBrokenWidevineHal && view != null) {
                                                        runCatching {
                                                            view.evaluateJavascript(
                                                                "(function(){try{if(navigator&&navigator.requestMediaKeySystemAccess&&!navigator.__neliWvGuard){navigator.__neliWvGuard=true;var orig=navigator.requestMediaKeySystemAccess.bind(navigator);navigator.requestMediaKeySystemAccess=function(ks,cfg){var k=(ks||'').toLowerCase();if(k.indexOf('widevine')>=0||k.indexOf('playready')>=0||k.indexOf('fairplay')>=0){return Promise.reject(new DOMException('Unsupported keySystem','NotSupportedError'));}return orig(ks,cfg);};}}catch(e){}})();",
                                                                null
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                            loadUrl(embedUrl)
                                            webViewRef = this
                                        }
                                    },
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .testTag("trailer_preview_youtube_webview")
                                )
                            }
                        }

                        is TrailerPreviewMode.StreamHighlight -> {
                            val previewExoPlayer = remember(mode.streamUrl) {
                                ExoPlayer.Builder(
                                    context,
                                    com.example.player.SafeMedia3RenderersFactory(context)
                                ).build().apply {
                                    setMediaItem(MediaItem.fromUri(mode.streamUrl))
                                    repeatMode = Player.REPEAT_MODE_ONE
                                    playWhenReady = true
                                    prepare()
                                }
                            }
                            LaunchedEffect(previewExoPlayer, isPreviewMuted) {
                                previewExoPlayer.volume = if (isPreviewMuted) 0f else 1f
                            }
                            DisposableEffect(previewExoPlayer) {
                                onDispose {
                                    runCatching {
                                        previewExoPlayer.stop()
                                        previewExoPlayer.release()
                                    }
                                }
                            }
                            AndroidView(
                                factory = { ctx ->
                                    PlayerView(ctx).apply {
                                        layoutParams = ViewGroup.LayoutParams(
                                            ViewGroup.LayoutParams.MATCH_PARENT,
                                            ViewGroup.LayoutParams.MATCH_PARENT
                                        )
                                        useController = false
                                        resizeMode = AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                                        player = previewExoPlayer
                                    }
                                },
                                modifier = Modifier
                                    .fillMaxSize()
                                    .testTag("trailer_preview_exo_view")
                            )
                            // Mute / Unmute Toggle (48.dp touch target)
                            IconButton(
                                onClick = { isPreviewMuted = !isPreviewMuted },
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .padding(8.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xAA080A12))
                                    .testTag("trailer_preview_mute_button")
                            ) {
                                Icon(
                                    imageVector = if (isPreviewMuted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                                    contentDescription = if (isPreviewMuted) "Unmute preview" else "Mute preview",
                                    tint = Color.White,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }

                        is TrailerPreviewMode.StaticBackdrop -> {
                            NeliCinemaArtworkImage(
                                mediaId = media.id,
                                primaryUrl = MediaContentRepository.resolveMediaImageUrlForContent(media, isBackdrop = true),
                                secondaryUrl = MediaContentRepository.resolveMediaImageUrlForContent(media, isBackdrop = false),
                                isBackdrop = true,
                                contentDescription = media.cleanDisplayTitle,
                                modifier = Modifier.fillMaxSize()
                            )
                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomStart)
                                    .padding(12.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(Color(0xCC0A0D16))
                                    .padding(horizontal = 10.dp, vertical = 5.dp)
                            ) {
                                Text(
                                    text = "Full movie ready to stream",
                                    color = NeliGenreCyan,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }

                // Metadata + Synopsis + CTA Actions
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (media.rating.isNotBlank()) {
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
                                    text = media.rating.take(3),
                                    color = NeliGold,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.ExtraBold
                                )
                            }
                        }
                        val metaLine = listOfNotNull(
                            media.releaseYear.take(4).takeIf { it.isNotBlank() },
                            media.primaryGenre.takeIf { it.isNotBlank() },
                            if (media.isSeries) "Series" else "Movie"
                        ).joinToString(" • ")
                        if (metaLine.isNotBlank()) {
                            Text(
                                text = metaLine,
                                color = NeliTextSecondary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    if (media.synopsis.isNotBlank()) {
                        Text(
                            text = media.synopsis,
                            color = NeliTextPrimary.copy(alpha = 0.88f),
                            fontSize = 12.5.sp,
                            lineHeight = 18.sp,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Button(
                            onClick = {
                                onDismiss()
                                onWatchNow(media)
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = Color.Transparent),
                            contentPadding = PaddingValues(0.dp),
                            shape = RoundedCornerShape(13.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .then(
                                    if (isTvMode) Modifier.tvButtonGrow(
                                        shape = RoundedCornerShape(13.dp),
                                        onClick = {
                                            onDismiss()
                                            onWatchNow(media)
                                        }
                                    ) else Modifier
                                )
                                .clip(RoundedCornerShape(13.dp))
                                .background(NeliLogoButtonBrush)
                                .testTag("trailer_preview_watch_now_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.PlayArrow,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (media.isSeries) "Watch Series" else "Watch Now",
                                color = Color.White,
                                fontWeight = FontWeight.Black,
                                fontSize = 14.sp
                            )
                        }

                        if (showMoreInfoButton) {
                            OutlinedButton(
                                onClick = {
                                    onDismiss()
                                    onOpenDetails(media)
                                },
                                shape = RoundedCornerShape(13.dp),
                                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.28f)),
                                contentPadding = PaddingValues(horizontal = 14.dp),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .then(
                                        if (isTvMode) Modifier.tvButtonGrow(
                                            shape = RoundedCornerShape(13.dp),
                                            onClick = {
                                                onDismiss()
                                                onOpenDetails(media)
                                            }
                                        ) else Modifier
                                    )
                                    .testTag("trailer_preview_details_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Info,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(17.dp)
                                )
                                Spacer(modifier = Modifier.width(5.dp))
                                Text(
                                    text = "Details",
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Compact 48.dp-accessible Trailer trigger pill for Hero Banners and Detail pages.
 */
@Composable
fun NeliTrailerChipButton(
    onClick: () -> Unit,
    isTvMode: Boolean = false,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .heightIn(min = if (isTvMode) 48.dp else 44.dp)
            .then(
                if (isTvMode) Modifier.tvButtonGrow(
                    shape = RoundedCornerShape(14.dp),
                    focusScale = 1.07f,
                    onClick = onClick
                ) else Modifier
            )
            .clip(RoundedCornerShape(if (isTvMode) 14.dp else 12.dp))
            .background(Color(0xB3161B2C))
            .border(1.dp, NeliGenreCyan.copy(alpha = 0.55f), RoundedCornerShape(if (isTvMode) 14.dp else 12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = if (isTvMode) 18.dp else 12.dp, vertical = if (isTvMode) 12.dp else 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Icon(
            imageVector = Icons.Default.Theaters,
            contentDescription = "Watch Trailer",
            tint = NeliGenreCyan,
            modifier = Modifier.size(if (isTvMode) 20.dp else 16.dp)
        )
        Text(
            text = "Trailer",
            color = Color.White,
            fontSize = if (isTvMode) 15.sp else 12.sp,
            fontWeight = FontWeight.ExtraBold
        )
    }
}
