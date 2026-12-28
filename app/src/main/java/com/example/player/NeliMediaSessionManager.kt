package com.example.player

import android.content.Context
import android.content.pm.PackageManager
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Bundle
import android.util.Log
import com.example.data.ChannelRepository
import com.example.data.MediaContentRepository
import com.example.model.LiveChannel
import com.example.model.MediaContent
import com.example.voice.NeliAndroidVoiceIntentAdapter
import com.example.voice.NeliVoiceAction
import com.example.voice.NeliVoiceCommand
import com.example.voice.NeliVoiceCommandRouter
import com.example.voice.NeliVoiceSource
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Snapshot of active NeliPlay playback shared between the platform [MediaSession]
 * and the AndroidX Media3 [NeliPlaybackMediaLibraryService].
 */
data class NeliActivePlaybackSnapshot(
    val title: String = "",
    val subtitle: String = "NeliPlay",
    val artworkUrl: String = "",
    val isActive: Boolean = false,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val isLive: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L
)

/**
 * Legacy voice command sealed hierarchy kept for compatibility; all active callbacks now route
 * through [NeliVoiceCommandRouter] so Mobile, Android TV, deep links, and Media3 share one pipeline.
 */
sealed class VoiceMediaCommand {
    data class PlaySearchQuery(val query: String) : VoiceMediaCommand()
    data object Pause : VoiceMediaCommand()
    data object Play : VoiceMediaCommand()
    data object StopAndExitPlayer : VoiceMediaCommand()
    data object Next : VoiceMediaCommand()
    data object Previous : VoiceMediaCommand()
    data class SeekTo(val positionMs: Long) : VoiceMediaCommand()
}

/**
 * Standard Android [MediaSession] manager enabling Google Assistant, Gemini, Android TV voice remotes,
 * Bluetooth media buttons, and system media controls to control NeliPlay cleanly via [NeliVoiceCommandRouter].
 */
object NeliMediaSessionManager {

    private const val TAG = "NeliMediaSession"
    private const val ALLOWED_ACTIONS =
        PlaybackState.ACTION_PLAY or
            PlaybackState.ACTION_PAUSE or
            PlaybackState.ACTION_PLAY_PAUSE or
            PlaybackState.ACTION_STOP or
            PlaybackState.ACTION_SEEK_TO or
            PlaybackState.ACTION_FAST_FORWARD or
            PlaybackState.ACTION_REWIND or
            PlaybackState.ACTION_SKIP_TO_NEXT or
            PlaybackState.ACTION_SKIP_TO_PREVIOUS or
            PlaybackState.ACTION_PLAY_FROM_SEARCH or
            PlaybackState.ACTION_PLAY_FROM_MEDIA_ID

    @Volatile
    private var mediaSession: MediaSession? = null

    @Volatile
    private var appContextRef: Context? = null

    @Volatile
    private var isTvEnvironment: Boolean = false

    private val _playbackSnapshot = MutableStateFlow(NeliActivePlaybackSnapshot())
    val playbackSnapshot: StateFlow<NeliActivePlaybackSnapshot> = _playbackSnapshot.asStateFlow()

    private val _voiceCommands = MutableSharedFlow<VoiceMediaCommand>(extraBufferCapacity = 16)
    val voiceCommands: SharedFlow<VoiceMediaCommand> = _voiceCommands.asSharedFlow()

    fun initialize(context: Context) {
        val appCtx = context.applicationContext
        appContextRef = appCtx
        isTvEnvironment = appCtx.packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK) ||
            appCtx.packageManager.hasSystemFeature("android.hardware.type.television")

        if (mediaSession != null) return
        try {
            val session = MediaSession(appCtx, "NeliPlayMediaSession")
            session.setCallback(object : MediaSession.Callback() {
                override fun onPlay() {
                    Log.d(TAG, "Voice/Media: onPlay")
                    routeFromSession(NeliVoiceCommand(action = NeliVoiceAction.RESUME_PLAYBACK, source = NeliVoiceSource.MEDIA_SESSION))
                }

                override fun onPause() {
                    Log.d(TAG, "Voice/Media: onPause")
                    routeFromSession(NeliVoiceCommand(action = NeliVoiceAction.PAUSE_PLAYBACK, source = NeliVoiceSource.MEDIA_SESSION))
                }

                override fun onStop() {
                    Log.d(TAG, "Voice/Media: onStop")
                    routeFromSession(NeliVoiceCommand(action = NeliVoiceAction.STOP_PLAYBACK, source = NeliVoiceSource.MEDIA_SESSION))
                }

                override fun onSkipToNext() {
                    Log.d(TAG, "Voice/Media: onSkipToNext")
                    routeFromSession(NeliVoiceCommand(action = NeliVoiceAction.NEXT_EPISODE, source = NeliVoiceSource.MEDIA_SESSION))
                }

                override fun onSkipToPrevious() {
                    Log.d(TAG, "Voice/Media: onSkipToPrevious")
                    routeFromSession(NeliVoiceCommand(action = NeliVoiceAction.PREVIOUS_EPISODE, source = NeliVoiceSource.MEDIA_SESSION))
                }

                override fun onFastForward() {
                    Log.d(TAG, "Voice/Media: onFastForward")
                    routeFromSession(
                        NeliVoiceCommand(
                            action = NeliVoiceAction.SEEK_FORWARD,
                            seekDeltaMs = NeliVoiceCommand.DEFAULT_SEEK_DELTA_MS,
                            source = NeliVoiceSource.MEDIA_SESSION
                        )
                    )
                }

                override fun onRewind() {
                    Log.d(TAG, "Voice/Media: onRewind")
                    routeFromSession(
                        NeliVoiceCommand(
                            action = NeliVoiceAction.SEEK_BACKWARD,
                            seekDeltaMs = NeliVoiceCommand.DEFAULT_SEEK_DELTA_MS,
                            source = NeliVoiceSource.MEDIA_SESSION
                        )
                    )
                }

                override fun onSeekTo(pos: Long) {
                    Log.d(TAG, "Voice/Media: onSeekTo($pos)")
                    routeFromSession(
                        NeliVoiceCommand(
                            action = NeliVoiceAction.SEEK_FORWARD,
                            seekPositionMs = pos.coerceAtLeast(0L),
                            source = NeliVoiceSource.MEDIA_SESSION
                        )
                    )
                }

                override fun onPlayFromMediaId(mediaId: String?, extras: Bundle?) {
                    val cleanId = mediaId?.trim()?.removePrefix("media:")?.removePrefix("channel:").orEmpty()
                    Log.d(TAG, "Voice/Media: onPlayFromMediaId('$cleanId')")
                    if (cleanId.isNotBlank()) {
                        routeFromSession(
                            NeliVoiceCommand(
                                action = NeliVoiceAction.PLAY_CONTENT,
                                contentId = cleanId,
                                source = NeliVoiceSource.MEDIA_SESSION
                            )
                        )
                    }
                }

                override fun onPlayFromSearch(query: String?, extras: Bundle?) {
                    val clean = query?.trim().orEmpty()
                    Log.d(TAG, "Voice/Media: onPlayFromSearch('$clean')")
                    if (clean.isBlank()) {
                        routeFromSession(
                            NeliVoiceCommand(
                                action = NeliVoiceAction.RESUME_PLAYBACK,
                                source = NeliVoiceSource.MEDIA_SESSION
                            )
                        )
                        return
                    }
                    val parsed = NeliAndroidVoiceIntentAdapter.parseNaturalLanguageCommand(
                        rawUtterance = clean,
                        defaultToPlay = true,
                        source = NeliVoiceSource.MEDIA_SESSION
                    ) ?: NeliVoiceCommand(
                        action = NeliVoiceAction.PLAY_CONTENT,
                        query = clean,
                        source = NeliVoiceSource.MEDIA_SESSION
                    )
                    routeFromSession(parsed)
                }

                override fun onCustomAction(action: String, extras: Bundle?) {
                    Log.d(TAG, "Voice/Media: onCustomAction('$action')")
                    val query = extras?.getString("query")
                        ?: extras?.getString("command")
                        ?: extras?.getString("title")
                        ?: ""
                    val contentId = extras?.getString("contentId")
                        ?: extras?.getString("id")
                        ?: ""
                    val section = extras?.getString("section") ?: ""
                    val structured = NeliVoiceCommand.fromWireMap(
                        actionName = action.removePrefix("com.nelitv.app.ACTION_").removePrefix("NELI_"),
                        query = query,
                        contentId = contentId,
                        sectionSlug = section,
                        source = NeliVoiceSource.EXTERNAL_AI_AGENT
                    )
                    val resolved = structured ?: NeliAndroidVoiceIntentAdapter.parseNaturalLanguageCommand(
                        rawUtterance = query.ifBlank { action.replace('_', ' ') },
                        defaultToPlay = false,
                        source = NeliVoiceSource.EXTERNAL_AI_AGENT
                    )
                    if (resolved != null) {
                        routeFromSession(resolved)
                    }
                }
            })
            session.setPlaybackState(
                PlaybackState.Builder()
                    .setActions(ALLOWED_ACTIONS)
                    .setState(PlaybackState.STATE_NONE, 0L, 1f)
                    .build()
            )
            session.isActive = true
            mediaSession = session
        } catch (t: Throwable) {
            Log.w(TAG, "MediaSession init skipped safely: ${t.message}")
        }
    }

    private fun routeFromSession(command: NeliVoiceCommand) {
        val ctx = appContextRef ?: return
        NeliVoiceCommandRouter.routeCommand(
            context = ctx,
            rawCommand = command,
            isTvDevice = isTvEnvironment
        )
    }

    fun emitVoiceSearchFromIntent(query: String) {
        val clean = query.trim()
        val ctx = appContextRef
        if (clean.isNotBlank() && ctx != null) {
            val parsed = NeliAndroidVoiceIntentAdapter.parseNaturalLanguageCommand(
                rawUtterance = clean,
                defaultToPlay = true,
                source = if (isTvEnvironment) NeliVoiceSource.ANDROID_TV_VOICE else NeliVoiceSource.ANDROID_ASSISTANT
            ) ?: NeliVoiceCommand(
                action = NeliVoiceAction.PLAY_CONTENT,
                query = clean,
                source = if (isTvEnvironment) NeliVoiceSource.ANDROID_TV_VOICE else NeliVoiceSource.ANDROID_ASSISTANT
            )
            NeliVoiceCommandRouter.routeCommand(ctx, parsed, isTvEnvironment)
        }
    }

    fun findDirectVoiceMatch(query: String): Pair<LiveChannel?, MediaContent?> {
        val q = query.trim().lowercase()
        if (q.length < 2) return null to null
        val matchedChannel = ChannelRepository.liveChannelsFlow.value.firstOrNull { ch ->
            ChannelRepository.isChannelAllowedInCurrentRegion(ch) && (
                ch.name.equals(q, ignoreCase = true) ||
                    ch.name.lowercase().contains(q)
                )
        }
        if (matchedChannel != null) return matchedChannel to null
        val matchedMedia = MediaContentRepository.mediaCatalog.value.firstOrNull { m ->
            m.published && m.hasPlayableStream && (
                m.title.equals(q, ignoreCase = true) ||
                    m.title.lowercase().contains(q)
                )
        }
        return null to matchedMedia
    }

    fun updatePlaybackState(
        title: String,
        subtitle: String = "NeliPlay",
        isPlaying: Boolean,
        isBuffering: Boolean = false,
        positionMs: Long = 0L,
        durationMs: Long = 0L,
        artworkUrl: String = "",
        isLive: Boolean = false
    ) {
        val safeTitle = title.ifBlank { "NeliPlay" }
        val safeSub = subtitle.ifBlank { "NeliPlay" }
        val safePos = positionMs.coerceAtLeast(0L)
        val safeDur = durationMs.coerceAtLeast(0L)

        _playbackSnapshot.value = NeliActivePlaybackSnapshot(
            title = safeTitle,
            subtitle = safeSub,
            artworkUrl = artworkUrl,
            isActive = true,
            isPlaying = isPlaying,
            isBuffering = isBuffering,
            isLive = isLive,
            positionMs = safePos,
            durationMs = safeDur
        )

        val session = mediaSession ?: return
        try {
            val stateCode = when {
                isBuffering -> PlaybackState.STATE_BUFFERING
                isPlaying -> PlaybackState.STATE_PLAYING
                else -> PlaybackState.STATE_PAUSED
            }
            val metaBuilder = MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, safeTitle)
                .putString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE, safeTitle)
                .putString(MediaMetadata.METADATA_KEY_ARTIST, safeSub)
            if (safeDur > 0L) {
                metaBuilder.putLong(MediaMetadata.METADATA_KEY_DURATION, safeDur)
            }
            session.setMetadata(metaBuilder.build())
            session.setPlaybackState(
                PlaybackState.Builder()
                    .setActions(ALLOWED_ACTIONS)
                    .setState(stateCode, safePos, if (isPlaying) 1f else 0f)
                    .build()
            )
            session.isActive = true
        } catch (_: Throwable) {
        }
    }

    fun updateStoppedState() {
        _playbackSnapshot.value = NeliActivePlaybackSnapshot()
        val session = mediaSession ?: return
        try {
            session.setPlaybackState(
                PlaybackState.Builder()
                    .setActions(ALLOWED_ACTIONS)
                    .setState(PlaybackState.STATE_STOPPED, 0L, 0f)
                    .build()
            )
        } catch (_: Throwable) {
        }
    }

    fun release() {
        _playbackSnapshot.value = NeliActivePlaybackSnapshot()
        try {
            mediaSession?.isActive = false
            mediaSession?.release()
        } catch (_: Throwable) {
        } finally {
            mediaSession = null
        }
    }
}
