package com.example.voice

import android.content.Context
import android.content.Intent
import android.util.Log
import com.example.data.NeliSubscriptionManager
import com.example.model.EpisodeItem
import com.example.model.LiveChannel
import com.example.model.MediaContent
import com.example.security.NeliMidnightSecurityManager
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import java.util.concurrent.ConcurrentLinkedQueue

/**
 * Validated UI & playback events emitted by [NeliVoiceCommandRouter] for Android Mobile
 * and Android TV shells to execute through their existing navigation and playback flows.
 */
sealed class NeliVoiceNavigationEvent {
    data class OpenSection(val section: NeliAppSection) : NeliVoiceNavigationEvent()
    data class OpenSearch(
        val query: String,
        val contentType: NeliVoiceContentType = NeliVoiceContentType.ANY
    ) : NeliVoiceNavigationEvent()
    data class OpenMediaDetails(val mediaId: String) : NeliVoiceNavigationEvent()
    data class PlayMedia(
        val media: MediaContent,
        val episode: EpisodeItem? = null
    ) : NeliVoiceNavigationEvent()
    data class PlayLiveChannel(val channel: LiveChannel) : NeliVoiceNavigationEvent()
    data class RequireSubscription(
        val title: String,
        val lockedChannel: LiveChannel? = null
    ) : NeliVoiceNavigationEvent()
    data object RequireMidnightAuth : NeliVoiceNavigationEvent()
    data class ShowNotice(val message: String) : NeliVoiceNavigationEvent()
    data class PlaybackControl(
        val action: NeliVoiceAction,
        val seekDeltaMs: Long = NeliVoiceCommand.DEFAULT_SEEK_DELTA_MS,
        val seekPositionMs: Long? = null
    ) : NeliVoiceNavigationEvent()
    data class DownloadContent(
        val query: String,
        val contentId: String = ""
    ) : NeliVoiceNavigationEvent()
    data class DeleteDownload(
        val query: String,
        val contentId: String = ""
    ) : NeliVoiceNavigationEvent()
    data object DeleteAllDownloads : NeliVoiceNavigationEvent()
    data class PlayDownloaded(
        val query: String,
        val contentId: String = ""
    ) : NeliVoiceNavigationEvent()
    data class UpdateWatchlist(
        val query: String,
        val contentId: String = "",
        val add: Boolean = true
    ) : NeliVoiceNavigationEvent()
    data object ClearWatchHistory : NeliVoiceNavigationEvent()
    data class SetComingSoonReminder(
        val query: String,
        val contentId: String = ""
    ) : NeliVoiceNavigationEvent()
    data class AudioControl(
        val action: NeliVoiceAction,
        val languageCode: String = ""
    ) : NeliVoiceNavigationEvent()
    data class RequestSignIn(
        val preferGoogle: Boolean = false,
        val openSignUp: Boolean = false,
        val emailHint: String = ""
    ) : NeliVoiceNavigationEvent()
    data object RequestSignOut : NeliVoiceNavigationEvent()
    data object OpenPremium : NeliVoiceNavigationEvent()
    data object NavigateBack : NeliVoiceNavigationEvent()
    data class DeferredContentCommand(
        val command: NeliVoiceCommand,
        val autoStartPlayback: Boolean
    ) : NeliVoiceNavigationEvent()
}

/**
 * Shared internal command router for NeliPlay Android Mobile & Android TV.
 *
 * - Validates every incoming [NeliVoiceCommand] and rejects unknown/unsafe actions cleanly.
 * - Buffers cold-start events until the UI collector attaches so voice launch intents are never lost.
 * - Keeps all routing completely decoupled from any single AI assistant vendor.
 */
object NeliVoiceCommandRouter {

    private const val TAG = "NeliVoiceRouter"

    private val _events = MutableSharedFlow<NeliVoiceNavigationEvent>(
        replay = 0,
        extraBufferCapacity = 24
    )
    val events: SharedFlow<NeliVoiceNavigationEvent> = _events.asSharedFlow()

    // Cold-start queue for intents arriving before Compose UI attaches to [events]
    private val pendingQueue = ConcurrentLinkedQueue<NeliVoiceNavigationEvent>()

    @Volatile
    private var hasActiveUiCollector: Boolean = false

    fun isUiCollectorActive(): Boolean = hasActiveUiCollector

    fun hasPendingEvents(): Boolean = pendingQueue.isNotEmpty()

    fun setUiCollectorActive(active: Boolean) {
        hasActiveUiCollector = active
        if (active) {
            drainPendingEvents()
        }
    }

    fun drainPendingEvents() {
        while (true) {
            val next = pendingQueue.poll() ?: break
            _events.tryEmit(next)
        }
    }

    private fun dispatchEvent(event: NeliVoiceNavigationEvent) {
        if (hasActiveUiCollector) {
            if (!_events.tryEmit(event)) {
                pendingQueue.add(event)
            }
        } else {
            pendingQueue.add(event)
        }
    }

    /**
     * Convenience entry point for Android [Intent]s (deep links, `MEDIA_PLAY_FROM_SEARCH`,
     * `ACTION_SEARCH`, `com.google.android.gms.actions.SEARCH_ACTION`).
     */
    fun dispatchIntent(
        context: Context,
        intent: Intent?,
        isTvDevice: Boolean
    ): Boolean {
        val cmd = NeliAndroidVoiceIntentAdapter.translateIntent(intent, isTelevision = isTvDevice)
            ?: return false
        return routeCommand(context = context, rawCommand = cmd, isTvDevice = isTvDevice)
    }

    /**
     * Routes a validated [NeliVoiceCommand] using NeliPlay's real catalog and entitlement checks.
     * Returns true if the command was valid and routed, false if rejected.
     */
    fun routeCommand(
        context: Context,
        rawCommand: NeliVoiceCommand,
        isTvDevice: Boolean
    ): Boolean {
        val command = rawCommand.validatedOrNull() ?: run {
            Log.w(TAG, "Rejected invalid or unsafe voice command: $rawCommand")
            return false
        }

        Log.d(
            TAG,
            "Routing command action=${command.action} query='${command.query}' id='${command.contentId}' section=${command.section} type=${command.contentType} src=${command.source.wireName}"
        )

        when (command.action) {
            NeliVoiceAction.OPEN_APP,
            NeliVoiceAction.OPEN_HOME -> {
                dispatchEvent(NeliVoiceNavigationEvent.OpenSection(NeliAppSection.HOME))
            }

            NeliVoiceAction.OPEN_LIVE_TV -> {
                dispatchEvent(NeliVoiceNavigationEvent.OpenSection(NeliAppSection.LIVE_TV))
            }

            NeliVoiceAction.OPEN_LIBRARY -> {
                dispatchEvent(NeliVoiceNavigationEvent.OpenSection(NeliAppSection.LIBRARY))
            }

            NeliVoiceAction.OPEN_DOWNLOADS -> {
                dispatchEvent(NeliVoiceNavigationEvent.OpenSection(NeliAppSection.DOWNLOADS))
            }

            NeliVoiceAction.OPEN_WATCH_HISTORY -> {
                dispatchEvent(NeliVoiceNavigationEvent.OpenSection(NeliAppSection.WATCH_HISTORY))
            }

            NeliVoiceAction.OPEN_ACCOUNT -> {
                dispatchEvent(NeliVoiceNavigationEvent.OpenSection(NeliAppSection.ACCOUNT))
            }

            NeliVoiceAction.OPEN_SETTINGS -> {
                dispatchEvent(NeliVoiceNavigationEvent.OpenSection(NeliAppSection.SETTINGS))
            }

            NeliVoiceAction.OPEN_MY_LIST -> {
                dispatchEvent(NeliVoiceNavigationEvent.OpenSection(NeliAppSection.MY_LIST))
            }

            NeliVoiceAction.OPEN_COMING_SOON -> {
                dispatchEvent(NeliVoiceNavigationEvent.OpenSection(NeliAppSection.COMING_SOON))
            }

            NeliVoiceAction.OPEN_PREMIUM -> {
                dispatchEvent(NeliVoiceNavigationEvent.OpenPremium)
            }

            NeliVoiceAction.SIGN_IN -> {
                dispatchEvent(
                    NeliVoiceNavigationEvent.RequestSignIn(
                        preferGoogle = false,
                        openSignUp = false,
                        emailHint = command.query.takeIf { it.contains("@") }.orEmpty()
                    )
                )
            }

            NeliVoiceAction.SIGN_IN_GOOGLE -> {
                dispatchEvent(
                    NeliVoiceNavigationEvent.RequestSignIn(
                        preferGoogle = true,
                        openSignUp = false
                    )
                )
            }

            NeliVoiceAction.SIGN_UP -> {
                dispatchEvent(
                    NeliVoiceNavigationEvent.RequestSignIn(
                        preferGoogle = false,
                        openSignUp = true,
                        emailHint = command.query.takeIf { it.contains("@") }.orEmpty()
                    )
                )
            }

            NeliVoiceAction.SIGN_OUT -> {
                dispatchEvent(NeliVoiceNavigationEvent.RequestSignOut)
            }

            NeliVoiceAction.GO_BACK -> {
                dispatchEvent(NeliVoiceNavigationEvent.NavigateBack)
            }

            NeliVoiceAction.DOWNLOAD_CONTENT -> {
                dispatchEvent(
                    NeliVoiceNavigationEvent.DownloadContent(
                        query = command.query,
                        contentId = command.contentId
                    )
                )
            }

            NeliVoiceAction.DELETE_DOWNLOAD -> {
                dispatchEvent(
                    NeliVoiceNavigationEvent.DeleteDownload(
                        query = command.query,
                        contentId = command.contentId
                    )
                )
            }

            NeliVoiceAction.DELETE_ALL_DOWNLOADS -> {
                dispatchEvent(NeliVoiceNavigationEvent.DeleteAllDownloads)
            }

            NeliVoiceAction.PLAY_DOWNLOADED -> {
                dispatchEvent(
                    NeliVoiceNavigationEvent.PlayDownloaded(
                        query = command.query,
                        contentId = command.contentId
                    )
                )
            }

            NeliVoiceAction.ADD_TO_WATCHLIST -> {
                dispatchEvent(
                    NeliVoiceNavigationEvent.UpdateWatchlist(
                        query = command.query,
                        contentId = command.contentId,
                        add = true
                    )
                )
            }

            NeliVoiceAction.REMOVE_FROM_WATCHLIST -> {
                dispatchEvent(
                    NeliVoiceNavigationEvent.UpdateWatchlist(
                        query = command.query,
                        contentId = command.contentId,
                        add = false
                    )
                )
            }

            NeliVoiceAction.CLEAR_WATCH_HISTORY -> {
                dispatchEvent(NeliVoiceNavigationEvent.ClearWatchHistory)
            }

            NeliVoiceAction.SET_REMINDER -> {
                dispatchEvent(
                    NeliVoiceNavigationEvent.SetComingSoonReminder(
                        query = command.query,
                        contentId = command.contentId
                    )
                )
            }

            NeliVoiceAction.MUTE_AUDIO,
            NeliVoiceAction.UNMUTE_AUDIO,
            NeliVoiceAction.VOLUME_UP,
            NeliVoiceAction.VOLUME_DOWN,
            NeliVoiceAction.SWITCH_AUDIO_LANGUAGE -> {
                dispatchEvent(
                    NeliVoiceNavigationEvent.AudioControl(
                        action = command.action,
                        languageCode = command.query.ifBlank { command.metadata["language"].orEmpty() }
                    )
                )
            }

            NeliVoiceAction.OPEN_SECTION -> {
                val targetSection = command.section ?: NeliAppSection.HOME
                when {
                    targetSection == NeliAppSection.PREMIUM -> {
                        dispatchEvent(NeliVoiceNavigationEvent.OpenPremium)
                    }
                    targetSection == NeliAppSection.SIGN_IN -> {
                        dispatchEvent(NeliVoiceNavigationEvent.RequestSignIn(preferGoogle = false, openSignUp = false))
                    }
                    targetSection == NeliAppSection.MIDNIGHT &&
                        !isTvDevice &&
                        !NeliMidnightSecurityManager.isMidnightUnlocked.value -> {
                        dispatchEvent(NeliVoiceNavigationEvent.RequireMidnightAuth)
                    }
                    else -> {
                        dispatchEvent(NeliVoiceNavigationEvent.OpenSection(targetSection))
                    }
                }
            }

            NeliVoiceAction.SEARCH_CONTENT -> {
                if (command.contentType == NeliVoiceContentType.MIDNIGHT &&
                    !isTvDevice &&
                    !NeliMidnightSecurityManager.isMidnightUnlocked.value
                ) {
                    dispatchEvent(NeliVoiceNavigationEvent.RequireMidnightAuth)
                } else {
                    dispatchEvent(
                        NeliVoiceNavigationEvent.OpenSearch(
                            query = command.query,
                            contentType = command.contentType
                        )
                    )
                }
            }

            NeliVoiceAction.GET_CONTENT_DETAILS,
            NeliVoiceAction.OPEN_CONTENT -> {
                resolveAndRouteContent(
                    context = context,
                    command = command,
                    autoStartPlayback = false,
                    isTvDevice = isTvDevice
                )
            }

            NeliVoiceAction.PLAY_CONTENT -> {
                resolveAndRouteContent(
                    context = context,
                    command = command,
                    autoStartPlayback = true,
                    isTvDevice = isTvDevice
                )
            }

            NeliVoiceAction.PAUSE_PLAYBACK,
            NeliVoiceAction.RESUME_PLAYBACK,
            NeliVoiceAction.STOP_PLAYBACK,
            NeliVoiceAction.NEXT_EPISODE,
            NeliVoiceAction.PREVIOUS_EPISODE,
            NeliVoiceAction.SEEK_FORWARD,
            NeliVoiceAction.SEEK_BACKWARD -> {
                dispatchEvent(
                    NeliVoiceNavigationEvent.PlaybackControl(
                        action = command.action,
                        seekDeltaMs = command.seekDeltaMs,
                        seekPositionMs = command.seekPositionMs
                    )
                )
            }
        }
        return true
    }

    private fun resolveAndRouteContent(
        context: Context,
        command: NeliVoiceCommand,
        autoStartPlayback: Boolean,
        isTvDevice: Boolean
    ) {
        val includeMidnight = isTvDevice || NeliMidnightSecurityManager.isMidnightUnlocked.value
        val isPremium = NeliSubscriptionManager.subscriptionState.value.isActiveNow

        // 1. Direct contentId match first
        if (command.contentId.isNotBlank()) {
            val exact = NeliUniversalContentSearchEngine.findByExactId(command.contentId)
            if (exact != null) {
                emitAuthorizedCandidate(
                    candidate = exact,
                    context = context,
                    autoStartPlayback = autoStartPlayback,
                    isTvDevice = isTvDevice,
                    isPremium = isPremium,
                    isMidnightUnlocked = includeMidnight
                )
                return
            }
        }

        // 2. Universal catalog search by spoken query
        val query = command.query.ifBlank { command.contentId }
        if (query.isBlank()) {
            dispatchEvent(NeliVoiceNavigationEvent.OpenSearch("", command.contentType))
            return
        }

        val outcome = NeliUniversalContentSearchEngine.searchLiveCatalog(
            rawQuery = query,
            contentType = command.contentType,
            includeMidnight = includeMidnight,
            playFirstResult = command.playFirstResult
        )

        when (outcome) {
            is NeliVoiceSearchOutcome.NoMatch -> {
                val catalogStillEmpty = com.example.data.MediaContentRepository.mediaCatalog.value.isEmpty() &&
                    !command.metadata.containsKey("deferred_retry_done")
                if (catalogStillEmpty) {
                    val retryCmd = command.copy(
                        metadata = command.metadata + ("deferred_retry_done" to "1")
                    )
                    dispatchEvent(
                        NeliVoiceNavigationEvent.DeferredContentCommand(
                            command = retryCmd,
                            autoStartPlayback = autoStartPlayback
                        )
                    )
                } else {
                    dispatchEvent(NeliVoiceNavigationEvent.OpenSearch(query, command.contentType))
                    dispatchEvent(
                        NeliVoiceNavigationEvent.ShowNotice("No match found for \"$query\" on NeliPlay")
                    )
                }
            }

            is NeliVoiceSearchOutcome.AmbiguousMatches -> {
                // Never silently play an unrelated title when results are ambiguous
                dispatchEvent(NeliVoiceNavigationEvent.OpenSearch(query, command.contentType))
            }

            is NeliVoiceSearchOutcome.UnambiguousMatch -> {
                emitAuthorizedCandidate(
                    candidate = outcome.bestMatch,
                    context = context,
                    autoStartPlayback = autoStartPlayback,
                    isTvDevice = isTvDevice,
                    isPremium = isPremium,
                    isMidnightUnlocked = includeMidnight
                )
            }
        }
    }

    private fun emitAuthorizedCandidate(
        candidate: NeliVoiceSearchCandidate,
        context: Context,
        autoStartPlayback: Boolean,
        isTvDevice: Boolean,
        isPremium: Boolean,
        isMidnightUnlocked: Boolean
    ) {
        when (
            val access = NeliUniversalContentSearchEngine.checkAccess(
                candidate = candidate,
                context = context,
                isTvDevice = isTvDevice,
                isPremiumActive = isPremium,
                isMidnightUnlocked = isMidnightUnlocked
            )
        ) {
            is NeliContentAccessDecision.Allowed -> {
                when (candidate) {
                    is NeliVoiceSearchCandidate.LiveChannelMatch -> {
                        dispatchEvent(NeliVoiceNavigationEvent.PlayLiveChannel(candidate.channel))
                    }
                    is NeliVoiceSearchCandidate.MediaMatch -> {
                        if (autoStartPlayback) {
                            dispatchEvent(
                                NeliVoiceNavigationEvent.PlayMedia(
                                    media = candidate.media,
                                    episode = candidate.matchedEpisode
                                )
                            )
                        } else {
                            dispatchEvent(NeliVoiceNavigationEvent.OpenMediaDetails(candidate.media.id))
                        }
                    }
                }
            }

            is NeliContentAccessDecision.RequiresSubscription -> {
                dispatchEvent(
                    NeliVoiceNavigationEvent.RequireSubscription(
                        title = access.title,
                        lockedChannel = access.lockedChannel
                    )
                )
            }

            is NeliContentAccessDecision.RequiresMidnightAuth -> {
                dispatchEvent(NeliVoiceNavigationEvent.RequireMidnightAuth)
            }

            is NeliContentAccessDecision.Unavailable -> {
                if (candidate is NeliVoiceSearchCandidate.MediaMatch) {
                    dispatchEvent(NeliVoiceNavigationEvent.OpenMediaDetails(candidate.media.id))
                }
                dispatchEvent(NeliVoiceNavigationEvent.ShowNotice(access.reason))
            }
        }
    }

    /**
     * Test-only helper to clear any buffered events between unit test runs.
     */
    internal fun resetForTesting() {
        pendingQueue.clear()
        hasActiveUiCollector = false
    }
}
