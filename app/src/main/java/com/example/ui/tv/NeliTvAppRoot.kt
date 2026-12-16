package com.example.ui.tv

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import com.example.model.LiveChannel
import com.example.model.MediaContent

/**
 * Strict 3-page Android TV Architecture:
 * 1. HOME (TV Browse with 16:9 Hero + 16:9 Landscape Rows, 0 ads)
 * 2. SEARCH (Fast Search powered by NeliSearchCoordinator, 0 ads)
 * 3. PLAYER (Dedicated Media3 ExoPlayer with RESIZE_MODE_FIT + D-Pad transport, 0 ads)
 */
enum class TvPrimaryPage {
    HOME,
    SEARCH,
    PLAYER
}

data class TvPlayableTarget(
    val id: String,
    val title: String,
    val streamUrl: String,
    val subtitle: String = "",
    val isLive: Boolean = false
)

@Composable
fun NeliTvAppRoot(
    channels: List<LiveChannel>,
    mediaCatalog: List<MediaContent>,
    modifier: Modifier = Modifier
) {
    var activePage by remember { mutableStateOf(TvPrimaryPage.HOME) }
    var previousPage by remember { mutableStateOf(TvPrimaryPage.HOME) }
    var activeTarget by remember { mutableStateOf<TvPlayableTarget?>(null) }

    val openMediaInTvPlayer: (MediaContent) -> Unit = { media ->
        val playableUrl = media.playbackSources.firstOrNull { it.streamUrl.isNotBlank() }?.streamUrl
            ?: media.streamUrl
        if (playableUrl.isNotBlank()) {
            previousPage = activePage
            activeTarget = TvPlayableTarget(
                id = media.id,
                title = media.title,
                streamUrl = playableUrl,
                subtitle = listOf(media.releaseYear, media.genre).filter { it.isNotBlank() }.joinToString(" • "),
                isLive = false
            )
            activePage = TvPrimaryPage.PLAYER
        }
    }

    val openChannelInTvPlayer: (LiveChannel) -> Unit = { channel ->
        if (channel.streamUrl.isNotBlank()) {
            previousPage = activePage
            activeTarget = TvPlayableTarget(
                id = channel.id,
                title = channel.name,
                streamUrl = channel.streamUrl,
                subtitle = "LIVE TV",
                isLive = true
            )
            activePage = TvPrimaryPage.PLAYER
        }
    }

    BackHandler(enabled = activePage != TvPrimaryPage.HOME) {
        when (activePage) {
            TvPrimaryPage.PLAYER -> {
                activeTarget = null
                activePage = if (previousPage == TvPrimaryPage.SEARCH) TvPrimaryPage.SEARCH else TvPrimaryPage.HOME
            }
            TvPrimaryPage.SEARCH -> {
                activePage = TvPrimaryPage.HOME
            }
            TvPrimaryPage.HOME -> Unit
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF06070B))
            .testTag("neli_tv_app_root")
    ) {
        when (activePage) {
            TvPrimaryPage.HOME -> {
                NeliTvHomePage(
                    channels = channels,
                    mediaCatalog = mediaCatalog,
                    onOpenSearch = { activePage = TvPrimaryPage.SEARCH },
                    onSelectMedia = openMediaInTvPlayer,
                    onSelectChannel = openChannelInTvPlayer
                )
            }
            TvPrimaryPage.SEARCH -> {
                NeliTvSearchPage(
                    channels = channels,
                    mediaCatalog = mediaCatalog,
                    onBack = { activePage = TvPrimaryPage.HOME },
                    onSelectMedia = openMediaInTvPlayer,
                    onSelectChannel = openChannelInTvPlayer
                )
            }
            TvPrimaryPage.PLAYER -> {
                val target = activeTarget
                if (target != null) {
                    NeliTvPlayerPage(
                        target = target,
                        onBack = {
                            activeTarget = null
                            activePage = if (previousPage == TvPrimaryPage.SEARCH) TvPrimaryPage.SEARCH else TvPrimaryPage.HOME
                        }
                    )
                } else {
                    activePage = TvPrimaryPage.HOME
                }
            }
        }
    }
}
