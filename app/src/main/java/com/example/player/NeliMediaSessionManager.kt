package com.example.player

import android.content.Context
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Bundle
import android.util.Log
import com.example.data.ChannelRepository
import com.example.data.MediaContentRepository
import com.example.model.LiveChannel
import com.example.model.MediaContent
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/**
 * Voice Assistant Action emitted by Standard Android [MediaSession] callbacks
 * (Google Assistant, Android TV Voice Remote, Bluetooth/Headset Media Buttons, & Android Auto).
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
 * Standard Android [MediaSession] manager enabling Google Assistant and any Android voice assistant
 * to control NeliPlay: voice search ("Play Azam Sport 1 on NeliPlay", "Search Spider-Man on NeliPlay"),
 * Play / Pause / Resume / Stop / Exit / Next / Previous / Seek, and active media metadata reporting.
 */
object NeliMediaSessionManager {

    private const val TAG = "NeliMediaSession"
    private const val ALLOWED_ACTIONS =
        PlaybackState.ACTION_PLAY or
            PlaybackState.ACTION_PAUSE or
            PlaybackState.ACTION_PLAY_PAUSE or
            PlaybackState.ACTION_STOP or
            PlaybackState.ACTION_SEEK_TO or
            PlaybackState.ACTION_SKIP_TO_NEXT or
            PlaybackState.ACTION_SKIP_TO_PREVIOUS or
            PlaybackState.ACTION_PLAY_FROM_SEARCH

    @Volatile
    private var mediaSession: MediaSession? = null

    private val _voiceCommands = MutableSharedFlow<VoiceMediaCommand>(extraBufferCapacity = 16)
    val voiceCommands: SharedFlow<VoiceMediaCommand> = _voiceCommands.asSharedFlow()

    fun initialize(context: Context) {
        if (mediaSession != null) return
        try {
            val session = MediaSession(context.applicationContext, "NeliPlayMediaSession")
            session.setCallback(object : MediaSession.Callback() {
                override fun onPlay() {
                    Log.d(TAG, "Voice/Media: onPlay")
                    _voiceCommands.tryEmit(VoiceMediaCommand.Play)
                }

                override fun onPause() {
                    Log.d(TAG, "Voice/Media: onPause")
                    _voiceCommands.tryEmit(VoiceMediaCommand.Pause)
                }

                override fun onStop() {
                    Log.d(TAG, "Voice/Media: onStop")
                    _voiceCommands.tryEmit(VoiceMediaCommand.StopAndExitPlayer)
                }

                override fun onSkipToNext() {
                    Log.d(TAG, "Voice/Media: onSkipToNext")
                    _voiceCommands.tryEmit(VoiceMediaCommand.Next)
                }

                override fun onSkipToPrevious() {
                    Log.d(TAG, "Voice/Media: onSkipToPrevious")
                    _voiceCommands.tryEmit(VoiceMediaCommand.Previous)
                }

                override fun onSeekTo(pos: Long) {
                    Log.d(TAG, "Voice/Media: onSeekTo($pos)")
                    _voiceCommands.tryEmit(VoiceMediaCommand.SeekTo(pos.coerceAtLeast(0L)))
                }

                override fun onPlayFromSearch(query: String?, extras: Bundle?) {
                    val clean = query?.trim().orEmpty()
                    Log.d(TAG, "Voice/Media: onPlayFromSearch('$clean')")
                    if (clean.isNotBlank()) {
                        _voiceCommands.tryEmit(VoiceMediaCommand.PlaySearchQuery(clean))
                    } else {
                        _voiceCommands.tryEmit(VoiceMediaCommand.Play)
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

    fun emitVoiceSearchFromIntent(query: String) {
        val clean = query.trim()
        if (clean.isNotBlank()) {
            _voiceCommands.tryEmit(VoiceMediaCommand.PlaySearchQuery(clean))
        }
    }

    /**
     * Resolves a spoken voice search query against Live TV channels first, then Movies/Series.
     * Returns either a matched [LiveChannel] or a matched [MediaContent] if exact/strong match exists.
     */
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
        durationMs: Long = 0L
    ) {
        val session = mediaSession ?: return
        try {
            val stateCode = when {
                isBuffering -> PlaybackState.STATE_BUFFERING
                isPlaying -> PlaybackState.STATE_PLAYING
                else -> PlaybackState.STATE_PAUSED
            }
            val metaBuilder = MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, title.ifBlank { "NeliPlay" })
                .putString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE, title.ifBlank { "NeliPlay" })
                .putString(MediaMetadata.METADATA_KEY_ARTIST, subtitle.ifBlank { "NeliPlay" })
            if (durationMs > 0L) {
                metaBuilder.putLong(MediaMetadata.METADATA_KEY_DURATION, durationMs)
            }
            session.setMetadata(metaBuilder.build())
            session.setPlaybackState(
                PlaybackState.Builder()
                    .setActions(ALLOWED_ACTIONS)
                    .setState(stateCode, positionMs.coerceAtLeast(0L), if (isPlaying) 1f else 0f)
                    .build()
            )
            session.isActive = true
        } catch (_: Throwable) {
        }
    }

    fun updateStoppedState() {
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
        try {
            mediaSession?.isActive = false
            mediaSession?.release()
        } catch (_: Throwable) {
        } finally {
            mediaSession = null
        }
    }
}
