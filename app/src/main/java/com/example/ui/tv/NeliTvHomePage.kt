package com.example.ui.tv

import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import com.example.ads.NeliDirectAdItem
import com.example.ads.NeliDirectAdsManager
import com.example.data.UserLocationManager
import com.example.model.LiveChannel
import com.example.model.MediaContent
import com.example.ui.theme.NeliGenreCyan
import com.example.ui.theme.NeliMagenta
import kotlinx.coroutines.delay

/**
 * Cinema-Grade Android TV Home Page (Zero Sidebar — strictly 3-page TV architecture):
 * - Top Bar: Official transparent NeliPlay Wordmark | Centered Search Pill | Mic AI Button | Scan Install App QR Button.
 * - Large Responsive Full-Bleed Hero Slider (Google TV style) + unclickable TZ-only Classic Brand slide.
 * - Complete MovieBox-style Categories: Recently Added, Movies, Short TV, Series, Swahili Narrated,
 *   Live TV Channels, Kids & Animation, Action & Sci-Fi, and Midnight (18+).
 * - Smooth Gemini-style growing halo focus effect on every remote-navigable card and button.
 */
@Composable
fun NeliTvHomePage(
    channels: List<LiveChannel>,
    mediaCatalog: List<MediaContent>,
    isRefreshing: Boolean = false,
    onRefreshCatalog: () -> Unit = {},
    onOpenSearch: () -> Unit,
    onOpenQrInstallPopup: () -> Unit,
    onSelectMedia: (MediaContent) -> Unit,
    onSelectShortTv: (MediaContent, List<MediaContent>) -> Unit,
    onSelectChannel: (LiveChannel) -> Unit,
    modifier: Modifier = Modifier
) {
    val tvContext = LocalContext.current
    val directSponsorAds by NeliDirectAdsManager.ads.collectAsState()
    val regionInfo by UserLocationManager.regionInfo.collectAsState()
    val rotationSeed by com.example.data.MediaContentRepository.catalogRotationSeed.collectAsState()
    val continueWatchingAll by com.example.data.NeliWatchProgressManager.continueWatching.collectAsState()
    val continueWatchingRow = remember(continueWatchingAll) {
        com.example.data.NeliWatchProgressManager
            .filterRecentForHomeContinueWatching(continueWatchingAll)
            .take(14)
    }

    val tzTvSliderAds = remember(directSponsorAds, regionInfo.countryCode) {
        NeliDirectAdsManager.getActiveAdsForPlacement(
            context = tvContext,
            placement = NeliDirectAdsManager.PLACEMENT_SLIDER,
            countryCode = regionInfo.countryCode,
            isMidnightContext = false
        )
    }

    val isSwahiliItem: (MediaContent) -> Boolean = remember {
        { item ->
            item.isSwahiliNarratedMovie ||
                item.narrated ||
                item.genre.contains("swahili", true) ||
                item.genre.contains("tafsiri", true) ||
                item.narrationLanguage.contains("swahili", true)
        }
    }

    val safeMedia = remember(mediaCatalog) {
        mediaCatalog
            .filter { it.published && !it.isAdultContent }
            .sortedWith(
                compareByDescending<MediaContent> { it.hasPlayableStream }
                    .thenByDescending { it.posterUrl.contains("image.tmdb.org", ignoreCase = true) }
                    .thenByDescending { it.releaseYear.take(4).toIntOrNull() ?: 0 }
            )
    }

    // Keep international movies & series separated from Swahili Narrated so Hero, Recently Added,
    // Movies, and Series show crisp international cinema while Swahili has its own dedicated section.
    val internationalMedia = remember(safeMedia) {
        val nonSwahili = safeMedia.filter { !isSwahiliItem(it) }
        nonSwahili.ifEmpty { safeMedia }
    }

    val heroItems = remember(internationalMedia, rotationSeed) {
        val pool = internationalMedia
            .filter { !it.isVerticalShortDrama && (it.backdropUrl.isNotBlank() || it.posterUrl.isNotBlank()) }
            .take(15)
        val rotated = if (rotationSeed > 0L) {
            com.example.data.MediaContentRepository.rotateMediaListForSeed(pool, rotationSeed, "tv_hero")
        } else pool
        rotated.take(5).ifEmpty { internationalMedia.take(3) }
    }

    val tvSlides = remember(heroItems, tzTvSliderAds) {
        buildList<Any> {
            heroItems.forEachIndexed { idx, media ->
                add(media)
                if (idx == 0 && tzTvSliderAds.isNotEmpty()) {
                    add(tzTvSliderAds.first())
                }
            }
            if (heroItems.isEmpty() && tzTvSliderAds.isNotEmpty()) {
                add(tzTvSliderAds.first())
            }
        }
    }

    val heroIds = remember(heroItems) { heroItems.map { it.id }.toSet() }

    // Cleanly arranged MovieBox/Google TV Categories (deduplicated & ordered, refreshable)
    val recentlyAddedRow = remember(internationalMedia, heroIds, rotationSeed) {
        val fresh = internationalMedia
            .filter { !it.isVerticalShortDrama && it.id !in heroIds }
            .sortedWith(
                compareByDescending<MediaContent> { it.releaseYear.take(4).toIntOrNull() ?: 0 }
                    .thenByDescending { it.hasPlayableStream }
                    .thenByDescending { it.posterUrl.contains("image.tmdb.org", ignoreCase = true) }
            )
            .take(40)
        val rotated = if (rotationSeed > 0L) {
            com.example.data.MediaContentRepository.rotateMediaListForSeed(fresh, rotationSeed, "tv_recent")
        } else fresh
        rotated.take(24).ifEmpty { internationalMedia.filter { !it.isVerticalShortDrama }.take(24) }
    }
    val moviesRow = remember(internationalMedia) {
        internationalMedia
            .filter { !it.isSeries && !it.isVerticalShortDrama }
            .take(36)
    }
    val shortTvRow = remember(safeMedia) {
        safeMedia.filter { it.isVerticalShortDrama }.take(36)
    }
    val seriesRow = remember(internationalMedia, safeMedia) {
        val intlSeries = internationalMedia.filter { it.isSeries && !it.isVerticalShortDrama }.take(36)
        intlSeries.ifEmpty { safeMedia.filter { it.isSeries && !it.isVerticalShortDrama }.take(36) }
    }
    val swahiliRow = remember(safeMedia) {
        safeMedia.filter { isSwahiliItem(it) && !it.isVerticalShortDrama }.take(36)
    }
    val liveRow = remember(channels, regionInfo.isTanzania) {
        com.example.data.ChannelRepository.getPrioritizedAllChannels(channels)
            .filter { it.streamUrl.isNotBlank() && com.example.data.ChannelRepository.isChannelAllowedInCurrentRegion(it) }
            .take(32)
    }
    val kidsRow = remember(internationalMedia) {
        internationalMedia.filter {
            !it.isVerticalShortDrama && (
                it.isKids ||
                    it.isAnime ||
                    it.genre.contains("animation", true) ||
                    it.genre.contains("family", true) ||
                    it.genre.contains("kids", true) ||
                    it.genre.contains("cartoon", true)
                )
        }.take(28)
    }
    val actionSciFiRow = remember(internationalMedia) {
        internationalMedia.filter {
            !it.isVerticalShortDrama && (
                it.genre.contains("action", true) ||
                    it.genre.contains("sci-fi", true) ||
                    it.genre.contains("adventure", true) ||
                    it.genre.contains("thriller", true)
                )
        }.take(28)
    }
    val midnightRow = remember(mediaCatalog) {
        mediaCatalog.filter { it.published && it.isAdultContent }.take(28)
    }
    val tvTasteProfile by com.example.data.NeliUserTasteEngine.tasteProfile.collectAsState()
    val tvBecauseYouWatched = remember(safeMedia, continueWatchingRow, tvTasteProfile.updatedAtMs) {
        com.example.data.NeliUserTasteEngine.buildBecauseYouWatchedRail(
            mediaCatalog = safeMedia,
            continueWatching = continueWatchingRow,
            limit = 14
        )
    }
    val tvTopTenItems = remember(internationalMedia, rotationSeed) {
        val pool = internationalMedia
            .filter { !it.isVerticalShortDrama && it.posterUrl.isNotBlank() }
            .sortedWith(
                compareByDescending<MediaContent> { it.hasPlayableStream }
                    .thenByDescending { (it.rating.toDoubleOrNull() ?: 6.5) * 10.0 }
                    .thenByDescending { it.releaseYear.take(4).toIntOrNull() ?: 0 }
            )
            .distinctBy { it.posterUrl.ifBlank { it.id } }
            .take(18)
        val rotated = if (rotationSeed > 0L && pool.size > 10) {
            com.example.data.MediaContentRepository.rotateMediaListForSeed(pool, rotationSeed, "tv_top10")
        } else pool
        rotated.take(10)
    }
    var tvPreviewTrailerMedia by remember { mutableStateOf<MediaContent?>(null) }

    val categoryPills = remember(
        moviesRow.size,
        seriesRow.size,
        shortTvRow.size,
        swahiliRow.size,
        liveRow.size,
        kidsRow.size,
        actionSciFiRow.size,
        midnightRow.size
    ) {
        buildList {
            add("All")
            if (moviesRow.isNotEmpty()) add("Movies")
            if (seriesRow.isNotEmpty()) add("Series")
            if (shortTvRow.isNotEmpty()) add("Short TV")
            if (swahiliRow.isNotEmpty()) add("Swahili")
            if (liveRow.isNotEmpty()) add("Live TV")
            if (kidsRow.isNotEmpty()) add("Kids & Anime")
            if (actionSciFiRow.isNotEmpty()) add("Action & Sci-Fi")
            if (midnightRow.isNotEmpty()) add("Midnight")
        }
    }
    var selectedCategory by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("All") }

    tvPreviewTrailerMedia?.let { trailerMedia ->
        com.example.ui.components.NeliTrailerPreviewDialog(
            media = trailerMedia,
            isTvMode = true,
            showMoreInfoButton = false,
            onWatchNow = { target ->
                tvPreviewTrailerMedia = null
                onSelectMedia(target)
            },
            onOpenDetails = { target ->
                tvPreviewTrailerMedia = null
                onSelectMedia(target)
            },
            onDismiss = { tvPreviewTrailerMedia = null }
        )
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colorStops = arrayOf(
                        0.0f to Color(0xFF0A1228),
                        0.28f to Color(0xFF050814),
                        1.0f to Color(0xFF040711)
                    )
                )
            )
            .testTag("tv_home_page")
    ) {
        val responsiveHeroHeight = (maxHeight * 0.56f).coerceIn(360.dp, 490.dp)

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 56.dp),
            verticalArrangement = Arrangement.spacedBy(26.dp)
        ) {
            // 1. TOP BAR: NeliPlay Transparent Wordmark (Left) | Search + Mic + Install App QR (Center-Right)
            item(key = "tv_top_bar") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 42.dp, vertical = 18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    // Official transparent NeliPlay gradient wordmark
                    Image(
                        painter = painterResource(id = R.drawable.neliplay_wordmark_logo),
                        contentDescription = "NeliPlay",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .height(42.dp)
                            .width(156.dp)
                            .testTag("tv_home_wordmark_logo")
                    )

                    // Center-Right Action Cluster: Search Pill + Mic Voice AI + Scan Install App QR
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        // Centered Search Button
                        Row(
                            modifier = Modifier
                                .tvButtonGrow(
                                    shape = RoundedCornerShape(26.dp),
                                    focusScale = 1.07f,
                                    onClick = onOpenSearch
                                )
                                .clip(RoundedCornerShape(26.dp))
                                .background(Color(0xFF0E1730))
                                .border(1.dp, com.example.ui.theme.NeliPink.copy(alpha = 0.35f), RoundedCornerShape(26.dp))
                                .clickable(onClick = onOpenSearch)
                                .padding(horizontal = 24.dp, vertical = 12.dp)
                                .testTag("tv_home_search_button"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Search,
                                contentDescription = "Search",
                                tint = NeliGenreCyan,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = "Search movies, series, live TV...",
                                color = Color.White.copy(alpha = 0.92f),
                                fontSize = 14.5.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }

                        // Refresh Content Button (10s max sync + fresh rotation on Android TV)
                        Row(
                            modifier = Modifier
                                .tvButtonGrow(
                                    shape = RoundedCornerShape(26.dp),
                                    focusScale = 1.08f,
                                    onClick = { if (!isRefreshing) onRefreshCatalog() }
                                )
                                .clip(RoundedCornerShape(26.dp))
                                .background(Color(0xFF0E1730))
                                .border(1.dp, if (isRefreshing) NeliMagenta else Color(0xFF283E6B), RoundedCornerShape(26.dp))
                                .clickable(enabled = !isRefreshing, onClick = onRefreshCatalog)
                                .padding(horizontal = 16.dp, vertical = 12.dp)
                                .testTag("tv_home_refresh_button"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (isRefreshing) {
                                CircularProgressIndicator(
                                    color = NeliMagenta,
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(18.dp)
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Default.Refresh,
                                    contentDescription = "Refresh content",
                                    tint = NeliGenreCyan,
                                    modifier = Modifier.size(19.dp)
                                )
                            }
                            Text(
                                text = if (isRefreshing) "Syncing..." else "Refresh",
                                color = Color.White,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        // Scan / Install App QR Code Button
                        Row(
                            modifier = Modifier
                                .tvButtonGrow(
                                    shape = RoundedCornerShape(26.dp),
                                    focusScale = 1.08f,
                                    onClick = onOpenQrInstallPopup
                                )
                                .clip(RoundedCornerShape(26.dp))
                                .background(Color(0xFF0E1730))
                                .border(1.2.dp, NeliGenreCyan.copy(alpha = 0.60f), RoundedCornerShape(26.dp))
                                .clickable(onClick = onOpenQrInstallPopup)
                                .padding(horizontal = 18.dp, vertical = 12.dp)
                                .testTag("tv_home_install_app_qr_button"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.QrCodeScanner,
                                contentDescription = "Scan to Install App",
                                tint = NeliGenreCyan,
                                modifier = Modifier.size(19.dp)
                            )
                            Text(
                                text = "Install App",
                                color = Color.White,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }

            // 2. LARGE CINEMATIC RESPONSIVE HERO SLIDER (Movies + Unclickable TZ-Only Classic Brand Slide)
            if (tvSlides.isNotEmpty()) {
                item(key = "tv_hero_cinema_slider") {
                    var heroFocused by remember { mutableStateOf(false) }
                    var activeSlideIdx by remember(tvSlides.size) { mutableIntStateOf(0) }
                    val safeSlideIdx = activeSlideIdx.coerceIn(0, tvSlides.lastIndex)
                    val currentSlide = tvSlides[safeSlideIdx]
                    val isCurrentSlidePlayableMovie = currentSlide is MediaContent

                    LaunchedEffect(tvSlides.size, heroFocused, isCurrentSlidePlayableMovie) {
                        if (tvSlides.size > 1 && (!heroFocused || !isCurrentSlidePlayableMovie)) {
                            while (true) {
                                delay(7_000L)
                                activeSlideIdx = (activeSlideIdx + 1) % tvSlides.size
                            }
                        }
                    }

                    val heroInteractiveModifier = if (currentSlide is MediaContent) {
                        Modifier
                            .onFocusChanged { heroFocused = it.isFocused || it.hasFocus }
                            .tvCardGrow(
                                shape = RoundedCornerShape(24.dp),
                                focusScale = 1.02f,
                                onClick = { onSelectMedia(currentSlide) }
                            )
                            .clickable { onSelectMedia(currentSlide) }
                    } else {
                        // Classic Brand TV slide is 100% unclickable & non-focusable
                        Modifier.focusable(enabled = false)
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 42.dp)
                            .height(responsiveHeroHeight)
                            .then(heroInteractiveModifier)
                            .clip(RoundedCornerShape(24.dp))
                            .background(Color(0xFF0E111B))
                            .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(24.dp))
                            .testTag("tv_home_hero_card")
                    ) {
                        when (currentSlide) {
                            is MediaContent -> {
                                com.example.ui.screens.NeliCinemaArtworkImage(
                                    mediaId = currentSlide.id,
                                    primaryUrl = currentSlide.backdropUrl.ifBlank { currentSlide.posterUrl },
                                    secondaryUrl = currentSlide.posterUrl,
                                    isBackdrop = true,
                                    contentDescription = currentSlide.title,
                                    modifier = Modifier.fillMaxSize()
                                )
                                // Deep Google TV dual vignette (left + bottom) so typography shines cleanly
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(
                                            Brush.horizontalGradient(
                                                0.0f to Color(0xF005070C),
                                                0.48f to Color(0x9E05070C),
                                                0.78f to Color(0x2205070C),
                                                1.0f to Color.Transparent
                                            )
                                        )
                                )
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(
                                            Brush.verticalGradient(
                                                0.0f to Color.Transparent,
                                                0.58f to Color.Transparent,
                                                1.0f to Color(0xEB05070C)
                                            )
                                        )
                                )

                                Column(
                                    modifier = Modifier
                                        .align(Alignment.BottomStart)
                                        .fillMaxWidth(0.62f)
                                        .padding(horizontal = 36.dp, vertical = 32.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Text(
                                        text = if (currentSlide.isSeries) "FEATURED SERIES" else "FEATURED MOVIE",
                                        color = NeliGenreCyan,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        letterSpacing = 1.6.sp
                                    )
                                    Text(
                                        text = currentSlide.title,
                                        color = Color.White,
                                        fontSize = 36.sp,
                                        fontWeight = FontWeight.Black,
                                        maxLines = 2,
                                        lineHeight = 40.sp,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = listOf(
                                            currentSlide.releaseYear,
                                            currentSlide.genre,
                                            currentSlide.rating.takeIf { it.isNotBlank() }?.let { "★ $it" }
                                        ).filterNotNull().filter { it.isNotBlank() }.joinToString("  •  "),
                                        color = Color(0xFFE2E8F0),
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (currentSlide.synopsis.isNotBlank()) {
                                        Text(
                                            text = currentSlide.synopsis,
                                            color = Color(0xFFB8C4D8),
                                            fontSize = 13.5.sp,
                                            lineHeight = 19.sp,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(14.dp))
                                                .background(com.example.ui.theme.NeliPinkOrangeBrush)
                                                .padding(horizontal = 24.dp, vertical = 12.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.PlayArrow,
                                                contentDescription = null,
                                                tint = Color.White,
                                                modifier = Modifier.size(22.dp)
                                            )
                                            Text(
                                                text = "Watch Now",
                                                color = Color.White,
                                                fontWeight = FontWeight.ExtraBold,
                                                fontSize = 15.5.sp
                                            )
                                        }

                                        com.example.ui.components.NeliTrailerChipButton(
                                            onClick = { tvPreviewTrailerMedia = currentSlide },
                                            isTvMode = true,
                                            modifier = Modifier.testTag("tv_home_hero_trailer_button")
                                        )
                                    }
                                }
                            }

                            is NeliDirectAdItem -> {
                                // Unclickable TZ-only Classic Brand sponsor showcase fitted cleanly with zero cropping
                                AsyncImage(
                                    model = ImageRequest.Builder(tvContext)
                                        .data(currentSlide.resolvedImageModel())
                                        .crossfade(true)
                                        .build(),
                                    contentDescription = currentSlide.advertiserName.ifBlank { "Sponsored" },
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(Color(0xFF12080A))
                                )
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopStart)
                                        .padding(20.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(Color.Black.copy(alpha = 0.72f))
                                        .padding(horizontal = 12.dp, vertical = 5.dp)
                                ) {
                                    Text(
                                        text = "Sponsored • TZ",
                                        color = Color(0xFFFFD54F),
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.ExtraBold
                                    )
                                }
                            }
                        }

                        // Slide Indicator Dots
                        if (tvSlides.size > 1) {
                            Row(
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .padding(end = 30.dp, bottom = 24.dp),
                                horizontalArrangement = Arrangement.spacedBy(7.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                tvSlides.indices.forEach { dotIdx ->
                                    val selected = dotIdx == safeSlideIdx
                                    Box(
                                        modifier = Modifier
                                            .height(7.dp)
                                            .width(if (selected) 26.dp else 8.dp)
                                            .clip(RoundedCornerShape(4.dp))
                                            .background(if (selected) Color.White else Color.White.copy(alpha = 0.35f))
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 2B. D-PAD CATEGORY FILTER BAR (Instant 1-Click Switching Between All / Movies / Series / Short TV / Swahili / Live TV / Kids / Action / Midnight)
            item(key = "tv_category_filter_bar") {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 42.dp, vertical = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    items(categoryPills, key = { "tv_cat_pill_$it" }) { pill ->
                        val isSelected = selectedCategory == pill
                        Box(
                            modifier = Modifier
                                .tvButtonGrow(
                                    shape = RoundedCornerShape(22.dp),
                                    focusScale = 1.08f,
                                    onClick = { selectedCategory = pill }
                                )
                                .clip(RoundedCornerShape(22.dp))
                                .background(
                                    if (isSelected) {
                                        Brush.horizontalGradient(listOf(NeliMagenta, Color(0xFF7C3AED)))
                                    } else {
                                        Brush.horizontalGradient(listOf(Color(0xFF141826), Color(0xFF141826)))
                                    }
                                )
                                .border(
                                    width = if (isSelected) 1.5.dp else 1.dp,
                                    color = if (isSelected) Color.White.copy(alpha = 0.85f) else Color.White.copy(alpha = 0.16f),
                                    shape = RoundedCornerShape(22.dp)
                                )
                                .clickable { selectedCategory = pill }
                                .padding(horizontal = 20.dp, vertical = 10.dp)
                                .testTag("tv_category_pill_${pill.lowercase().replace(" ", "_")}")
                        ) {
                            Text(
                                text = pill,
                                color = Color.White,
                                fontSize = 14.sp,
                                fontWeight = if (isSelected) FontWeight.ExtraBold else FontWeight.SemiBold
                            )
                        }
                    }
                }
            }

            if (selectedCategory != "All") {
                // Focused Single-Category Clean Multi-Row Grid View for effortless TV browsing
                when (selectedCategory) {
                    "Live TV" -> {
                        item(key = "tv_cat_header_live") {
                            TvLandscapeRowHeader(title = "Live TV Channels (${liveRow.size})")
                        }
                        val channelChunks = liveRow.chunked(4)
                        items(channelChunks.size, key = { "tv_cat_live_row_$it" }) { rowIdx ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 42.dp),
                                horizontalArrangement = Arrangement.spacedBy(18.dp)
                            ) {
                                channelChunks[rowIdx].forEach { channel ->
                                    TvLandscapeCard(
                                        title = channel.name,
                                        subtitle = "LIVE TV",
                                        imageUrl = channel.thumbnailUrl,
                                        badgeText = "LIVE",
                                        badgeColor = Color(0xFFE11D48),
                                        testTag = "tv_cat_live_${channel.id}",
                                        onClick = { onSelectChannel(channel) },
                                        cardWidth = null,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                                repeat(4 - channelChunks[rowIdx].size) {
                                    Spacer(modifier = Modifier.weight(1f))
                                }
                            }
                        }
                    }
                    "Short TV" -> {
                        item(key = "tv_cat_header_short") {
                            TvLandscapeRowHeader(title = "Short TV  •  Use ▲ ▼ Remote to Surf (${shortTvRow.size})")
                        }
                        val shortChunks = shortTvRow.chunked(5)
                        items(shortChunks.size, key = { "tv_cat_short_row_$it" }) { rowIdx ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 42.dp),
                                horizontalArrangement = Arrangement.spacedBy(18.dp)
                            ) {
                                shortChunks[rowIdx].forEach { shortItem ->
                                    TvShortDramaCard(
                                        shortItem = shortItem,
                                        onClick = { onSelectShortTv(shortItem, shortTvRow) },
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                                repeat(5 - shortChunks[rowIdx].size) {
                                    Spacer(modifier = Modifier.weight(1f))
                                }
                            }
                        }
                    }
                    else -> {
                        val activeItems = when (selectedCategory) {
                            "Movies" -> moviesRow
                            "Series" -> seriesRow
                            "Swahili" -> swahiliRow
                            "Kids & Anime" -> kidsRow
                            "Action & Sci-Fi" -> actionSciFiRow
                            "Midnight" -> midnightRow
                            else -> moviesRow
                        }
                        item(key = "tv_cat_header_$selectedCategory") {
                            TvLandscapeRowHeader(title = "$selectedCategory (${activeItems.size})")
                        }
                        val mediaChunks = activeItems.chunked(4)
                        items(mediaChunks.size, key = { "tv_cat_${selectedCategory}_row_$it" }) { rowIdx ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 42.dp),
                                horizontalArrangement = Arrangement.spacedBy(18.dp)
                            ) {
                                mediaChunks[rowIdx].forEach { media ->
                                    val epCount = remember(media.id) {
                                        com.example.data.MediaContentRepository.getEpisodesForSeries(media.id).size
                                    }
                                    val badge = when {
                                        media.isSeries && epCount > 0 -> "$epCount EPS"
                                        isSwahiliItem(media) -> "SWAHILI"
                                        media.rating.isNotBlank() -> "★ ${media.rating}"
                                        else -> null
                                    }
                                    TvLandscapeCard(
                                        title = media.title,
                                        subtitle = listOf(media.releaseYear, media.genre).filter { it.isNotBlank() }.joinToString(" • "),
                                        imageUrl = media.backdropUrl.ifBlank { media.posterUrl },
                                        badgeText = badge,
                                        badgeColor = if (media.isSeries) Color(0xFF7C3AED) else Color(0xCC0A0D16),
                                        testTag = "tv_cat_card_${media.id}",
                                        onClick = { onSelectMedia(media) },
                                        cardWidth = null,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                                repeat(4 - mediaChunks[rowIdx].size) {
                                    Spacer(modifier = Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }
            } else {
                // 2C. CONTINUE WATCHING ROW (Instant 1-click D-pad Resume on Android TV)
                if (continueWatchingRow.isNotEmpty()) {
                    item(key = "tv_row_continue_watching") {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            TvLandscapeRowHeader(title = "Continue Watching")
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 42.dp),
                                horizontalArrangement = Arrangement.spacedBy(18.dp)
                            ) {
                                items(continueWatchingRow, key = { "tv_cw_${it.id}" }) { entry ->
                                    val remainingMins = ((entry.durationMs - entry.lastPositionMs).coerceAtLeast(0L) / 60_000L).toInt()
                                    val badgeLabel = if (entry.durationMs > 60_000L && remainingMins >= 1) {
                                        "${remainingMins}m left"
                                    } else {
                                        "Resume • ${entry.progressPercent}%"
                                    }
                                    TvLandscapeCard(
                                        title = entry.title,
                                        subtitle = entry.subtitle.ifBlank { entry.lastLineLabel },
                                        imageUrl = entry.posterUrl,
                                        badgeText = badgeLabel,
                                        badgeColor = NeliMagenta,
                                        progressFraction = (entry.progressPercent / 100f).coerceIn(0.05f, 1f),
                                        testTag = "tv_cw_card_${entry.id}",
                                        onClick = {
                                            val matched = mediaCatalog.firstOrNull {
                                                it.id == entry.id || (entry.seriesId.isNotBlank() && it.id == entry.seriesId)
                                            }
                                            if (matched != null) {
                                                onSelectMedia(matched)
                                            } else if (entry.streamUrl.isNotBlank()) {
                                                onSelectMedia(
                                                    MediaContent(
                                                        id = entry.id,
                                                        title = entry.title,
                                                        type = if (entry.isSeries) "series" else "movie",
                                                        posterUrl = entry.posterUrl,
                                                        backdropUrl = entry.posterUrl,
                                                        streamUrl = entry.streamUrl,
                                                        genre = entry.genre.ifBlank { "Cinema" },
                                                        duration = "",
                                                        rating = "",
                                                        synopsis = "",
                                                        published = true
                                                    )
                                                )
                                            }
                                        }
                                    )
                                }
                            }
                        }
                    }
                }

                // 2D. PERSONALIZED "BECAUSE YOU WATCHED" ROW ON ANDROID TV
                if (tvBecauseYouWatched != null) {
                    item(key = "tv_row_because_you_watched") {
                        TvMediaHorizontalRow(
                            title = tvBecauseYouWatched.headerTitle,
                            items = tvBecauseYouWatched.items,
                            tagPrefix = "tv_byw",
                            onSelectMedia = onSelectMedia
                        )
                    }
                }

                // 2E. NETFLIX-STYLE "TOP 10 TODAY" RANKED ROW ON ANDROID TV (Oversized Numerals 1..10)
                if (tvTopTenItems.isNotEmpty()) {
                    item(key = "tv_row_top_10_today") {
                        com.example.ui.components.NeliTopTenTodayRail(
                            items = tvTopTenItems,
                            countryName = regionInfo.countryName,
                            isTvMode = true,
                            onMediaSelected = onSelectMedia
                        )
                    }
                }

                // 3. RECENTLY ADDED ROW (International New Releases)
                if (recentlyAddedRow.isNotEmpty()) {
                    item(key = "tv_row_recently_added") {
                        TvMediaHorizontalRow(
                            title = "Recently Added",
                            items = recentlyAddedRow,
                            tagPrefix = "tv_recent",
                            onSelectMedia = onSelectMedia
                        )
                    }
                }

                // 4. MOVIES ROW (International Feature Films)
                if (moviesRow.isNotEmpty()) {
                    item(key = "tv_row_movies") {
                        TvMediaHorizontalRow(
                            title = "Movies",
                            items = moviesRow,
                            tagPrefix = "tv_movie",
                            onSelectMedia = onSelectMedia
                        )
                    }
                }

                // 5. SHORT TV ROW (9:16 Vertical Cards -> Launches Instant Up/Down Remote ShortTV Player)
                if (shortTvRow.isNotEmpty()) {
                    item(key = "tv_row_short_tv") {
                        TvShortDramaHorizontalRow(
                            title = "Short TV  •  Use ▲ ▼ Remote to Surf",
                            items = shortTvRow,
                            onSelectShort = { chosen -> onSelectShortTv(chosen, shortTvRow) }
                        )
                    }
                }

                // 6. SERIES ROW
                if (seriesRow.isNotEmpty()) {
                    item(key = "tv_row_series") {
                        TvMediaHorizontalRow(
                            title = "Series",
                            items = seriesRow,
                            tagPrefix = "tv_series",
                            onSelectMedia = onSelectMedia
                        )
                    }
                }

                // 7. SWAHILI NARRATED ROW (Dedicated Tafsiri Section)
                if (swahiliRow.isNotEmpty()) {
                    item(key = "tv_row_swahili") {
                        TvMediaHorizontalRow(
                            title = "Swahili Narrated",
                            items = swahiliRow,
                            tagPrefix = "tv_swahili",
                            onSelectMedia = onSelectMedia
                        )
                    }
                }

                // 8. LIVE TV CHANNELS ROW
                if (liveRow.isNotEmpty()) {
                    item(key = "tv_row_live") {
                        TvLandscapeRowHeader(title = "Live TV Channels")
                        Spacer(modifier = Modifier.height(12.dp))
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 42.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(18.dp)
                        ) {
                            items(liveRow, key = { "tv_live_${it.id}" }) { channel ->
                                TvLandscapeCard(
                                    title = channel.name,
                                    subtitle = "LIVE TV",
                                    imageUrl = channel.thumbnailUrl,
                                    badgeText = "LIVE",
                                    badgeColor = Color(0xFFE11D48),
                                    testTag = "tv_live_card_${channel.id}",
                                    onClick = { onSelectChannel(channel) }
                                )
                            }
                        }
                    }
                }

                // 9. KIDS & ANIMATION ROW
                if (kidsRow.isNotEmpty()) {
                    item(key = "tv_row_kids") {
                        TvMediaHorizontalRow(
                            title = "Kids & Animation",
                            items = kidsRow,
                            tagPrefix = "tv_kids",
                            onSelectMedia = onSelectMedia
                        )
                    }
                }

                // 10. ACTION & SCI-FI ROW
                if (actionSciFiRow.isNotEmpty()) {
                    item(key = "tv_row_action") {
                        TvMediaHorizontalRow(
                            title = "Action & Sci-Fi",
                            items = actionSciFiRow,
                            tagPrefix = "tv_action",
                            onSelectMedia = onSelectMedia
                        )
                    }
                }

                // 11. MIDNIGHT (18+) ROW
                if (midnightRow.isNotEmpty()) {
                    item(key = "tv_row_midnight") {
                        TvMediaHorizontalRow(
                            title = "Midnight • 18+",
                            items = midnightRow,
                            tagPrefix = "tv_midnight",
                            onSelectMedia = onSelectMedia
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TvMediaHorizontalRow(
    title: String,
    items: List<MediaContent>,
    tagPrefix: String,
    onSelectMedia: (MediaContent) -> Unit
) {
    Column {
        TvLandscapeRowHeader(title = title)
        Spacer(modifier = Modifier.height(12.dp))
        LazyRow(
            contentPadding = PaddingValues(horizontal = 42.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            items(items, key = { "${tagPrefix}_${it.id}" }) { media ->
                val epCount = remember(media.id) {
                    com.example.data.MediaContentRepository.getEpisodesForSeries(media.id).size
                }
                val badge = when {
                    media.isSeries && epCount > 0 -> "$epCount EPS"
                    media.hasSwahiliBadge -> "SWAHILI"
                    media.rating.isNotBlank() -> "★ ${media.rating}"
                    else -> null
                }
                TvLandscapeCard(
                    title = media.cleanDisplayTitle,
                    subtitle = listOf(media.releaseYear, media.genre).filter { it.isNotBlank() }.joinToString(" • "),
                    imageUrl = media.backdropUrl.ifBlank { media.posterUrl },
                    badgeText = badge,
                    badgeColor = when {
                        media.hasSwahiliBadge -> NeliMagenta
                        media.isSeries -> Color(0xFF7C3AED)
                        else -> Color(0xCC0A0D16)
                    },
                    testTag = "${tagPrefix}_card_${media.id}",
                    onClick = { onSelectMedia(media) }
                )
            }
        }
    }
}

@Composable
private fun TvShortDramaHorizontalRow(
    title: String,
    items: List<MediaContent>,
    onSelectShort: (MediaContent) -> Unit
) {
    Column {
        TvLandscapeRowHeader(title = title)
        Spacer(modifier = Modifier.height(12.dp))
        LazyRow(
            contentPadding = PaddingValues(horizontal = 42.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            items(items, key = { "tv_short_${it.id}" }) { shortItem ->
                TvShortDramaCard(
                    shortItem = shortItem,
                    onClick = { onSelectShort(shortItem) },
                    modifier = Modifier.width(164.dp)
                )
            }
        }
    }
}

@Composable
private fun TvShortDramaCard(
    shortItem: MediaContent,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    Column(
        modifier = modifier
            .tvCardGrow(
                shape = RoundedCornerShape(16.dp),
                focusScale = 1.07f,
                onClick = onClick
            )
            .clip(RoundedCornerShape(16.dp))
            .background(Color(0xFF121624))
            .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .testTag("tv_short_card_${shortItem.id}")
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(0.68f)
                .background(Color(0xFF0A0D14))
        ) {
            com.example.ui.screens.NeliCinemaArtworkImage(
                mediaId = shortItem.id,
                primaryUrl = shortItem.posterUrl,
                secondaryUrl = shortItem.backdropUrl,
                isBackdrop = false,
                contentDescription = shortItem.title,
                modifier = Modifier.fillMaxSize()
            )
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(8.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(NeliMagenta)
                    .padding(horizontal = 7.dp, vertical = 2.dp)
            ) {
                Text(
                    text = "SHORT TV",
                    color = Color.White,
                    fontSize = 9.5.sp,
                    fontWeight = FontWeight.ExtraBold
                )
            }
        }
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = shortItem.title,
                color = Color.White,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            val shortEpCount = remember(shortItem.id) {
                com.example.data.MediaContentRepository.getEpisodesForSeries(shortItem.id).size
            }
            Text(
                text = if (shortEpCount > 1) "$shortEpCount Episodes" else "Quick Short",
                color = NeliGenreCyan,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun TvLandscapeRowHeader(title: String) {
    Text(
        text = title,
        color = Color.White,
        fontSize = 21.sp,
        fontWeight = FontWeight.ExtraBold,
        modifier = Modifier.padding(horizontal = 42.dp)
    )
}

@Composable
fun TvLandscapeCard(
    title: String,
    subtitle: String,
    imageUrl: String,
    testTag: String,
    onClick: () -> Unit,
    badgeText: String? = null,
    badgeColor: Color = Color(0xCC0A0D16),
    progressFraction: Float? = null,
    cardWidth: androidx.compose.ui.unit.Dp? = 256.dp,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    Column(
        modifier = modifier
            .then(if (cardWidth != null) Modifier.width(cardWidth) else Modifier)
            .tvCardGrow(
                shape = RoundedCornerShape(16.dp),
                focusScale = 1.07f,
                onClick = onClick
            )
            .clip(RoundedCornerShape(16.dp))
            .background(Color(0xFF131622))
            .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .testTag(testTag)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .background(Color(0xFF0A0D14))
        ) {
            com.example.ui.screens.NeliCinemaArtworkImage(
                mediaId = testTag,
                primaryUrl = imageUrl,
                secondaryUrl = "",
                isBackdrop = true,
                contentDescription = title,
                modifier = Modifier.fillMaxSize()
            )
            if (!badgeText.isNullOrBlank()) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(8.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(badgeColor)
                        .padding(horizontal = 7.dp, vertical = 3.dp)
                ) {
                    Text(
                        text = badgeText,
                        color = Color.White,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
            }
            if (progressFraction != null) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .height(4.dp)
                        .background(Color.White.copy(alpha = 0.25f))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(progressFraction.coerceIn(0.04f, 1f))
                            .height(4.dp)
                            .background(Brush.horizontalGradient(listOf(NeliMagenta, NeliGenreCyan)))
                    )
                }
            }
        }
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = title,
                color = Color.White,
                fontSize = 14.5.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (subtitle.isNotBlank()) {
                Text(
                    text = subtitle,
                    color = Color(0xFF94A3B8),
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
