package com.example.player

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.SimpleBasePlayer
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaSession
import com.example.MainActivity
import com.example.data.ChannelRepository
import com.example.data.MediaContentRepository
import com.example.voice.NeliAndroidVoiceIntentAdapter
import com.example.voice.NeliUniversalContentSearchEngine
import com.example.voice.NeliVoiceAction
import com.example.voice.NeliVoiceCommand
import com.example.voice.NeliVoiceCommandRouter
import com.example.voice.NeliVoiceSearchCandidate
import com.example.voice.NeliVoiceSearchOutcome
import com.example.voice.NeliVoiceSource
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * AndroidX Media3 [MediaLibraryService] exposing NeliPlay's safe public catalog browse tree,
 * universal voice search, and system/external playback controls synced with the live player
 * without instantiating a second ExoPlayer.
 */
@OptIn(UnstableApi::class)
class NeliPlaybackMediaLibraryService : MediaLibraryService() {

    private var mediaLibrarySession: MediaLibrarySession? = null
    private var bridgePlayer: NeliSessionBridgePlayer? = null
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private fun isTelevisionDevice(): Boolean {
        return packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK) ||
            packageManager.hasSystemFeature("android.hardware.type.television")
    }

    private fun bringAppToForegroundIfNeeded() {
        if (!NeliVoiceCommandRouter.isUiCollectorActive()) {
            val launchIntent = Intent(applicationContext, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            runCatching { startActivity(launchIntent) }
        }
    }

    override fun onCreate() {
        super.onCreate()
        val player = NeliSessionBridgePlayer(
            looper = Looper.getMainLooper(),
            appContext = applicationContext,
            isTv = isTelevisionDevice()
        )
        bridgePlayer = player

        val sessionActivityIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val sessionPendingIntent = PendingIntent.getActivity(
            this,
            SESSION_REQUEST_CODE,
            sessionActivityIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        mediaLibrarySession = MediaLibrarySession.Builder(this, player, libraryCallback)
            .setId(SESSION_ID)
            .setSessionActivity(sessionPendingIntent)
            .build()

        // Keep Media3 bridge player synced with real Mobile & Android TV playback state
        serviceScope.launch {
            NeliMediaSessionManager.playbackSnapshot.collectLatest { snapshot ->
                bridgePlayer?.applyPlaybackSnapshot(snapshot)
            }
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession? {
        return mediaLibrarySession
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        val snapshot = NeliMediaSessionManager.playbackSnapshot.value
        if (!snapshot.isActive || !snapshot.isPlaying) {
            stopSelf()
        }
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        serviceScope.cancel()
        mediaLibrarySession?.release()
        mediaLibrarySession = null
        bridgePlayer = null
        super.onDestroy()
    }

    private val libraryCallback = object : MediaLibrarySession.Callback {

        override fun onConnect(
            session: MediaSession,
            controller: MediaSession.ControllerInfo
        ): MediaSession.ConnectionResult {
            val baseResult = super.onConnect(session, controller)
            val sessionCommands = baseResult.availableSessionCommands.buildUpon()
                .add(androidx.media3.session.SessionCommand(NeliAndroidVoiceIntentAdapter.ACTION_EXTERNAL_AI_COMMAND, android.os.Bundle.EMPTY))
                .apply {
                    NeliVoiceAction.entries.forEach { act ->
                        add(androidx.media3.session.SessionCommand(act.name, android.os.Bundle.EMPTY))
                    }
                }
                .build()
            return MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                .setAvailableSessionCommands(sessionCommands)
                .setAvailablePlayerCommands(baseResult.availablePlayerCommands)
                .build()
        }

        override fun onCustomCommand(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
            customCommand: androidx.media3.session.SessionCommand,
            args: android.os.Bundle
        ): ListenableFuture<androidx.media3.session.SessionResult> {
            val actionName = if (customCommand.customAction == NeliAndroidVoiceIntentAdapter.ACTION_EXTERNAL_AI_COMMAND) {
                args.getString("action").orEmpty()
            } else {
                customCommand.customAction
            }
            val query = args.getString("query")
                ?: args.getString("command")
                ?: args.getString("title")
                ?: ""
            val contentId = args.getString("contentId") ?: args.getString("id") ?: ""
            val section = args.getString("section") ?: ""

            val parsed = NeliVoiceCommand.fromWireMap(
                actionName = actionName,
                query = query,
                contentId = contentId,
                sectionSlug = section,
                source = NeliVoiceSource.EXTERNAL_AI_AGENT
            ) ?: NeliAndroidVoiceIntentAdapter.parseNaturalLanguageCommand(
                rawUtterance = query.ifBlank { actionName.replace('_', ' ') },
                defaultToPlay = false,
                source = NeliVoiceSource.EXTERNAL_AI_AGENT
            )

            return if (parsed != null) {
                NeliVoiceCommandRouter.routeCommand(
                    context = applicationContext,
                    rawCommand = parsed,
                    isTvDevice = isTelevisionDevice()
                )
                bringAppToForegroundIfNeeded()
                Futures.immediateFuture(
                    androidx.media3.session.SessionResult(androidx.media3.session.SessionResult.RESULT_SUCCESS)
                )
            } else {
                Futures.immediateFuture(
                    androidx.media3.session.SessionResult(androidx.media3.session.SessionResult.RESULT_ERROR_BAD_VALUE)
                )
            }
        }

        override fun onGetLibraryRoot(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            params: LibraryParams?
        ): ListenableFuture<LibraryResult<MediaItem>> {
            val root = MediaItem.Builder()
                .setMediaId(ROOT_ID)
                .setMediaMetadata(
                    MediaMetadata.Builder()
                        .setTitle("NeliPlay")
                        .setIsBrowsable(true)
                        .setIsPlayable(false)
                        .setMediaType(MediaMetadata.MEDIA_TYPE_FOLDER_MIXED)
                        .build()
                )
                .build()
            return Futures.immediateFuture(LibraryResult.ofItem(root, params))
        }

        override fun onGetChildren(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            parentId: String,
            page: Int,
            pageSize: Int,
            params: LibraryParams?
        ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> {
            val items: List<MediaItem> = when (parentId) {
                ROOT_ID -> listOf(
                    buildFolderItem(FOLDER_MOVIES, "Movies", MediaMetadata.MEDIA_TYPE_FOLDER_MOVIES),
                    buildFolderItem(FOLDER_SERIES, "Series", MediaMetadata.MEDIA_TYPE_FOLDER_TV_SHOWS),
                    buildFolderItem(FOLDER_LIVE_TV, "Live TV", MediaMetadata.MEDIA_TYPE_FOLDER_MIXED),
                    buildFolderItem(FOLDER_SHORTS, "Short TV", MediaMetadata.MEDIA_TYPE_FOLDER_VIDEOS)
                )
                FOLDER_MOVIES -> MediaContentRepository.mediaCatalog.value
                    .filter { it.published && !it.isAdultContent && !it.isSeries && !it.isVerticalShortDrama && it.hasPlayableStream }
                    .take(25)
                    .map { buildSafeMediaItem("media:${it.id}", it.cleanDisplayTitle, it.genre, it.posterUrl, MediaMetadata.MEDIA_TYPE_MOVIE) }
                FOLDER_SERIES -> MediaContentRepository.mediaCatalog.value
                    .filter { it.published && !it.isAdultContent && it.isSeries && !it.isVerticalShortDrama && it.hasPlayableStream }
                    .take(25)
                    .map { buildSafeMediaItem("media:${it.id}", it.cleanDisplayTitle, it.genre, it.posterUrl, MediaMetadata.MEDIA_TYPE_TV_SHOW) }
                FOLDER_SHORTS -> MediaContentRepository.mediaCatalog.value
                    .filter { it.published && !it.isAdultContent && it.isVerticalShortDrama && it.hasPlayableStream }
                    .take(25)
                    .map { buildSafeMediaItem("media:${it.id}", it.cleanDisplayTitle, "Short TV", it.posterUrl, MediaMetadata.MEDIA_TYPE_VIDEO) }
                FOLDER_LIVE_TV -> ChannelRepository.liveChannelsFlow.value
                    .filter { ChannelRepository.isChannelAllowedInCurrentRegion(it) }
                    .take(30)
                    .map { buildSafeMediaItem("channel:${it.id}", it.name, it.country.ifBlank { "Live TV" }, it.thumbnailUrl, MediaMetadata.MEDIA_TYPE_VIDEO) }
                else -> emptyList()
            }
            val safePageSize = pageSize.coerceIn(1, 50)
            val fromIndex = (page.coerceAtLeast(0) * safePageSize).coerceAtMost(items.size)
            val toIndex = (fromIndex + safePageSize).coerceAtMost(items.size)
            return Futures.immediateFuture(
                LibraryResult.ofItemList(ImmutableList.copyOf(items.subList(fromIndex, toIndex)), params)
            )
        }

        override fun onGetItem(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            mediaId: String
        ): ListenableFuture<LibraryResult<MediaItem>> {
            val cleanId = mediaId.removePrefix("media:").removePrefix("channel:")
            val match = NeliUniversalContentSearchEngine.findByExactId(cleanId)
                ?: return Futures.immediateFuture(LibraryResult.ofError(LibraryResult.RESULT_ERROR_BAD_VALUE))
            if (match is NeliVoiceSearchCandidate.MediaMatch && MediaContentRepository.isMidnightMedia(match.media)) {
                return Futures.immediateFuture(LibraryResult.ofError(LibraryResult.RESULT_ERROR_PERMISSION_DENIED))
            }
            val item = candidateToMediaItem(match)
            return Futures.immediateFuture(LibraryResult.ofItem(item, null))
        }

        override fun onSearch(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            query: String,
            params: LibraryParams?
        ): ListenableFuture<LibraryResult<Void>> {
            val hits = searchMatchesForQuery(query)
            session.notifySearchResultChanged(browser, query, hits.size, params)
            return Futures.immediateFuture(LibraryResult.ofVoid(params))
        }

        override fun onGetSearchResult(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            query: String,
            page: Int,
            pageSize: Int,
            params: LibraryParams?
        ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> {
            val hits = searchMatchesForQuery(query).map { candidateToMediaItem(it) }
            val safePageSize = pageSize.coerceIn(1, 30)
            val fromIndex = (page.coerceAtLeast(0) * safePageSize).coerceAtMost(hits.size)
            val toIndex = (fromIndex + safePageSize).coerceAtMost(hits.size)
            return Futures.immediateFuture(
                LibraryResult.ofItemList(ImmutableList.copyOf(hits.subList(fromIndex, toIndex)), params)
            )
        }

        override fun onAddMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: MutableList<MediaItem>
        ): ListenableFuture<MutableList<MediaItem>> {
            val first = mediaItems.firstOrNull()
            val query = first?.requestMetadata?.searchQuery?.trim().orEmpty()
            val mediaId = first?.mediaId?.trim().orEmpty()
            val isTv = isTelevisionDevice()
            if (query.isNotBlank()) {
                val parsed = NeliAndroidVoiceIntentAdapter.parseNaturalLanguageCommand(
                    rawUtterance = query,
                    defaultToPlay = true,
                    source = NeliVoiceSource.MEDIA_SESSION
                ) ?: NeliVoiceCommand(
                    action = NeliVoiceAction.PLAY_CONTENT,
                    query = query,
                    source = NeliVoiceSource.MEDIA_SESSION
                )
                NeliVoiceCommandRouter.routeCommand(
                    context = applicationContext,
                    rawCommand = parsed,
                    isTvDevice = isTv
                )
                bringAppToForegroundIfNeeded()
            } else if (mediaId.isNotBlank()) {
                val cleanId = mediaId.removePrefix("media:").removePrefix("channel:")
                NeliVoiceCommandRouter.routeCommand(
                    context = applicationContext,
                    rawCommand = NeliVoiceCommand(
                        action = NeliVoiceAction.PLAY_CONTENT,
                        contentId = cleanId,
                        source = NeliVoiceSource.MEDIA_SESSION
                    ),
                    isTvDevice = isTv
                )
                bringAppToForegroundIfNeeded()
            }
            return Futures.immediateFuture(mediaItems)
        }
    }

    private fun searchMatchesForQuery(query: String): List<NeliVoiceSearchCandidate> {
        return when (
            val outcome = NeliUniversalContentSearchEngine.searchLiveCatalog(
                rawQuery = query,
                includeMidnight = false
            )
        ) {
            is NeliVoiceSearchOutcome.UnambiguousMatch -> outcome.allMatches
            is NeliVoiceSearchOutcome.AmbiguousMatches -> outcome.matches
            is NeliVoiceSearchOutcome.NoMatch -> emptyList()
        }
    }

    private fun candidateToMediaItem(candidate: NeliVoiceSearchCandidate): MediaItem {
        val prefix = if (candidate is NeliVoiceSearchCandidate.LiveChannelMatch) "channel:" else "media:"
        return buildSafeMediaItem(
            mediaId = "$prefix${candidate.id}",
            title = candidate.title,
            subtitle = candidate.subtitle,
            artworkUrl = candidate.artworkUrl,
            mediaType = MediaMetadata.MEDIA_TYPE_VIDEO
        )
    }

    private fun buildFolderItem(id: String, title: String, mediaType: Int): MediaItem {
        return MediaItem.Builder()
            .setMediaId(id)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(title)
                    .setIsBrowsable(true)
                    .setIsPlayable(false)
                    .setMediaType(mediaType)
                    .build()
            )
            .build()
    }

    private fun buildSafeMediaItem(
        mediaId: String,
        title: String,
        subtitle: String,
        artworkUrl: String,
        mediaType: Int
    ): MediaItem {
        val metaBuilder = MediaMetadata.Builder()
            .setTitle(title.ifBlank { "NeliPlay" })
            .setSubtitle(subtitle.ifBlank { "NeliPlay" })
            .setIsBrowsable(false)
            .setIsPlayable(true)
            .setMediaType(mediaType)
        if (artworkUrl.startsWith("https://", ignoreCase = true) || artworkUrl.startsWith("http://", ignoreCase = true)) {
            metaBuilder.setArtworkUri(Uri.parse(artworkUrl))
        }
        return MediaItem.Builder()
            .setMediaId(mediaId)
            .setMediaMetadata(metaBuilder.build())
            .build()
    }

    private class NeliSessionBridgePlayer(
        looper: Looper,
        private val appContext: Context,
        private val isTv: Boolean
    ) : SimpleBasePlayer(looper) {
        private var snapshot: NeliActivePlaybackSnapshot = NeliActivePlaybackSnapshot()

        fun applyPlaybackSnapshot(newSnapshot: NeliActivePlaybackSnapshot) {
            snapshot = newSnapshot
            invalidateState()
        }

        override fun getState(): State {
            val commands = Player.Commands.Builder()
                .addAll(
                    Player.COMMAND_PLAY_PAUSE,
                    Player.COMMAND_STOP,
                    Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM,
                    Player.COMMAND_SEEK_BACK,
                    Player.COMMAND_SEEK_FORWARD,
                    Player.COMMAND_SEEK_TO_NEXT,
                    Player.COMMAND_SEEK_TO_PREVIOUS,
                    Player.COMMAND_GET_CURRENT_MEDIA_ITEM,
                    Player.COMMAND_GET_METADATA
                )
                .build()

            val playbackState = when {
                !snapshot.isActive -> Player.STATE_IDLE
                snapshot.isBuffering -> Player.STATE_BUFFERING
                else -> Player.STATE_READY
            }

            val builder = State.Builder()
                .setAvailableCommands(commands)
                .setPlayWhenReady(snapshot.isPlaying, Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)
                .setPlaybackState(playbackState)
                .setContentPositionMs(snapshot.positionMs)

            if (snapshot.isActive && snapshot.title.isNotBlank()) {
                val metaBuilder = MediaMetadata.Builder()
                    .setTitle(snapshot.title)
                    .setSubtitle(snapshot.subtitle.ifBlank { "NeliPlay" })
                if (snapshot.artworkUrl.startsWith("http", ignoreCase = true)) {
                    metaBuilder.setArtworkUri(Uri.parse(snapshot.artworkUrl))
                }
                val itemData = MediaItemData.Builder("active_neli_media")
                    .setMediaMetadata(metaBuilder.build())
                    .setDurationUs(
                        if (snapshot.durationMs > 0L) snapshot.durationMs * 1_000L else androidx.media3.common.C.TIME_UNSET
                    )
                    .setIsSeekable(!snapshot.isLive)
                    .build()
                builder.setPlaylist(listOf(itemData))
                builder.setCurrentMediaItemIndex(0)
            }

            return builder.build()
        }

        override fun handleSetPlayWhenReady(playWhenReady: Boolean): ListenableFuture<*> {
            snapshot = snapshot.copy(isPlaying = playWhenReady)
            NeliVoiceCommandRouter.routeCommand(
                context = appContext,
                rawCommand = NeliVoiceCommand(
                    action = if (playWhenReady) NeliVoiceAction.RESUME_PLAYBACK else NeliVoiceAction.PAUSE_PLAYBACK,
                    source = NeliVoiceSource.MEDIA_SESSION
                ),
                isTvDevice = isTv
            )
            invalidateState()
            return Futures.immediateVoidFuture()
        }

        override fun handleStop(): ListenableFuture<*> {
            snapshot = NeliActivePlaybackSnapshot()
            NeliVoiceCommandRouter.routeCommand(
                context = appContext,
                rawCommand = NeliVoiceCommand(
                    action = NeliVoiceAction.STOP_PLAYBACK,
                    source = NeliVoiceSource.MEDIA_SESSION
                ),
                isTvDevice = isTv
            )
            invalidateState()
            return Futures.immediateVoidFuture()
        }

        override fun handleSeek(
            mediaItemIndex: Int,
            positionMs: Long,
            seekCommand: Int
        ): ListenableFuture<*> {
            val command = when (seekCommand) {
                Player.COMMAND_SEEK_TO_NEXT, Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM -> {
                    NeliVoiceCommand(
                        action = NeliVoiceAction.NEXT_EPISODE,
                        source = NeliVoiceSource.MEDIA_SESSION
                    )
                }
                Player.COMMAND_SEEK_TO_PREVIOUS, Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM -> {
                    NeliVoiceCommand(
                        action = NeliVoiceAction.PREVIOUS_EPISODE,
                        source = NeliVoiceSource.MEDIA_SESSION
                    )
                }
                Player.COMMAND_SEEK_BACK -> {
                    NeliVoiceCommand(
                        action = NeliVoiceAction.SEEK_BACKWARD,
                        seekDeltaMs = NeliVoiceCommand.DEFAULT_SEEK_DELTA_MS,
                        source = NeliVoiceSource.MEDIA_SESSION
                    )
                }
                Player.COMMAND_SEEK_FORWARD -> {
                    NeliVoiceCommand(
                        action = NeliVoiceAction.SEEK_FORWARD,
                        seekDeltaMs = NeliVoiceCommand.DEFAULT_SEEK_DELTA_MS,
                        source = NeliVoiceSource.MEDIA_SESSION
                    )
                }
                else -> {
                    NeliVoiceCommand(
                        action = NeliVoiceAction.SEEK_FORWARD,
                        seekPositionMs = positionMs.coerceAtLeast(0L),
                        source = NeliVoiceSource.MEDIA_SESSION
                    )
                }
            }
            NeliVoiceCommandRouter.routeCommand(
                context = appContext,
                rawCommand = command,
                isTvDevice = isTv
            )
            return Futures.immediateVoidFuture()
        }
    }

    companion object {
        private const val SESSION_ID = "neliplay_media3_library_session"
        private const val SESSION_REQUEST_CODE = 7401
        private const val ROOT_ID = "neli_root"
        private const val FOLDER_MOVIES = "neli_movies"
        private const val FOLDER_SERIES = "neli_series"
        private const val FOLDER_LIVE_TV = "neli_live_tv"
        private const val FOLDER_SHORTS = "neli_shorts"
    }
}
