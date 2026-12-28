package com.example.voice

import java.util.Locale

/**
 * Canonical internal NeliPlay voice & external assistant actions.
 * Provider-independent so Android Assistant, Android TV Voice, Media3 MediaSession,
 * deep links, and future AI adapters (Alexa, Gemini, Siri, Bixby, ChatGPT) all map
 * onto the exact same validated action set.
 */
enum class NeliVoiceAction {
    OPEN_APP,
    OPEN_HOME,
    OPEN_SECTION,
    SEARCH_CONTENT,
    GET_CONTENT_DETAILS,
    OPEN_CONTENT,
    PLAY_CONTENT,
    PAUSE_PLAYBACK,
    RESUME_PLAYBACK,
    STOP_PLAYBACK,
    NEXT_EPISODE,
    PREVIOUS_EPISODE,
    SEEK_FORWARD,
    SEEK_BACKWARD,
    OPEN_LIVE_TV,
    OPEN_LIBRARY,
    OPEN_DOWNLOADS,
    OPEN_WATCH_HISTORY,
    OPEN_ACCOUNT,
    OPEN_SETTINGS,
    OPEN_MY_LIST,
    OPEN_COMING_SOON,
    DOWNLOAD_CONTENT,
    DELETE_DOWNLOAD,
    DELETE_ALL_DOWNLOADS,
    PLAY_DOWNLOADED,
    ADD_TO_WATCHLIST,
    REMOVE_FROM_WATCHLIST,
    CLEAR_WATCH_HISTORY,
    SET_REMINDER,
    MUTE_AUDIO,
    UNMUTE_AUDIO,
    VOLUME_UP,
    VOLUME_DOWN,
    SWITCH_AUDIO_LANGUAGE;

    companion object {
        fun fromWireName(raw: String?): NeliVoiceAction? {
            val normalized = raw?.trim()?.uppercase(Locale.US)
                ?.replace('-', '_')
                ?.replace(' ', '_')
                .orEmpty()
            if (normalized.isEmpty()) return null
            return entries.firstOrNull { it.name == normalized }
        }
    }
}

/**
 * Supported NeliPlay top-level and secondary destinations across Mobile & Android TV.
 */
enum class NeliAppSection(val wireSlug: String) {
    HOME("home"),
    MOVIES("movies"),
    SERIES("series"),
    SHORT_TV("short-tv"),
    LIVE_TV("live-tv"),
    MIDNIGHT("midnight"),
    SEARCH("search"),
    LIBRARY("library"),
    DOWNLOADS("downloads"),
    WATCH_HISTORY("watch-history"),
    MY_LIST("my-list"),
    ACCOUNT("account"),
    SETTINGS("settings"),
    COMING_SOON("coming-soon");

    companion object {
        fun fromSlug(raw: String?): NeliAppSection? {
            val clean = raw?.trim()?.lowercase(Locale.US)
                ?.replace('_', '-')
                ?.replace(' ', '-')
                .orEmpty()
            return when (clean) {
                "home", "trending", "main", "nyumbani" -> HOME
                "movie", "movies", "films", "cinema", "filamu" -> MOVIES
                "series", "tv-series", "shows", "tv-shows", "dramas", "tamthilia" -> SERIES
                "short-tv", "short-drama", "short-dramas", "shorts", "shorttv", "reels" -> SHORT_TV
                "live", "live-tv", "livetv", "channels", "tv", "vituo" -> LIVE_TV
                "midnight", "18+", "adult", "late-night" -> MIDNIGHT
                "search", "discover", "discovery", "explore", "tafuta" -> SEARCH
                "library", "maktaba" -> LIBRARY
                "my-list", "mylist", "watchlist", "saved", "favorites", "favourites" -> MY_LIST
                "downloads", "download", "offline", "vipakuliwa" -> DOWNLOADS
                "watch-history", "history", "watched", "continue-watching", "historia" -> WATCH_HISTORY
                "account", "me", "profile", "akaunti", "wasifu" -> ACCOUNT
                "settings", "preferences", "mipangilio" -> SETTINGS
                "coming-soon", "comingsoon", "upcoming", "zinazokuja" -> COMING_SOON
                else -> null
            }
        }
    }
}

/**
 * Optional content-type hint extracted from voice queries or Android MediaStore focus extras.
 */
enum class NeliVoiceContentType {
    ANY,
    MOVIE,
    SERIES,
    EPISODE,
    SHORT_TV,
    LIVE_TV,
    MIDNIGHT
}

/**
 * Origin of a structured [NeliVoiceCommand] for auditability and multi-assistant routing.
 */
enum class NeliVoiceSource(val wireName: String) {
    ANDROID_ASSISTANT("android_assistant"),
    ANDROID_TV_VOICE("android_tv_voice"),
    DEEP_LINK("deep_link"),
    MEDIA_SESSION("media_session"),
    SYSTEM_SEARCH("system_search"),
    EXTERNAL_AI_AGENT("external_ai_agent"),
    FUTURE_PROVIDER_ADAPTER("future_provider_adapter")
}

/**
 * Validated internal structured command passed through [NeliVoiceCommandRouter].
 */
data class NeliVoiceCommand(
    val action: NeliVoiceAction,
    val query: String = "",
    val contentId: String = "",
    val section: NeliAppSection? = null,
    val contentType: NeliVoiceContentType = NeliVoiceContentType.ANY,
    val seekDeltaMs: Long = DEFAULT_SEEK_DELTA_MS,
    val seekPositionMs: Long? = null,
    val playFirstResult: Boolean = false,
    val source: NeliVoiceSource = NeliVoiceSource.ANDROID_ASSISTANT,
    val rawInput: String = "",
    val metadata: Map<String, String> = emptyMap()
) {
    companion object {
        const val DEFAULT_SEEK_DELTA_MS: Long = 15_000L
        const val MAX_QUERY_LENGTH: Int = 120
        const val MAX_CONTENT_ID_LENGTH: Int = 128
        const val MAX_SEEK_DELTA_MS: Long = 3_600_000L // 1 hour safety cap

        private val CONTROL_CHARS_REGEX = Regex("[\\p{Cntrl}&&[^\t]]+")
        private val SAFE_CONTENT_ID_REGEX = Regex("^[A-Za-z0-9_:\\-.]{1,128}$")

        fun sanitizeQuery(raw: String?): String {
            if (raw.isNullOrBlank()) return ""
            return raw
                .replace(CONTROL_CHARS_REGEX, " ")
                .replace(Regex("\\s+"), " ")
                .trim()
                .take(MAX_QUERY_LENGTH)
        }

        fun sanitizeContentId(raw: String?): String {
            val trimmed = raw?.trim().orEmpty()
            if (trimmed.isEmpty() || trimmed.length > MAX_CONTENT_ID_LENGTH) return ""
            // Reject URLs, path traversal, script tags, or arbitrary shell/URI injection
            if (trimmed.contains("://") || trimmed.contains("..") || trimmed.contains('/') ||
                trimmed.contains('\\') || trimmed.contains('<') || trimmed.contains('>')
            ) {
                return ""
            }
            return if (SAFE_CONTENT_ID_REGEX.matches(trimmed)) trimmed else ""
        }

        /**
         * Safely builds a validated command from an external wire action name (for future provider adapters).
         * Returns null when the action name is unknown or required parameters are invalid.
         */
        fun fromWireMap(
            actionName: String?,
            query: String? = null,
            contentId: String? = null,
            sectionSlug: String? = null,
            contentTypeName: String? = null,
            playFirstResult: Boolean = false,
            seekDeltaMs: Long = DEFAULT_SEEK_DELTA_MS,
            source: NeliVoiceSource = NeliVoiceSource.FUTURE_PROVIDER_ADAPTER
        ): NeliVoiceCommand? {
            val action = NeliVoiceAction.fromWireName(actionName) ?: return null
            val parsedType = contentTypeName?.trim()?.uppercase(Locale.US)?.let { name ->
                NeliVoiceContentType.entries.firstOrNull { it.name == name }
            } ?: NeliVoiceContentType.ANY
            val candidate = NeliVoiceCommand(
                action = action,
                query = sanitizeQuery(query),
                contentId = sanitizeContentId(contentId),
                section = NeliAppSection.fromSlug(sectionSlug),
                contentType = parsedType,
                seekDeltaMs = seekDeltaMs.coerceIn(1_000L, MAX_SEEK_DELTA_MS),
                playFirstResult = playFirstResult,
                source = source,
                rawInput = query.orEmpty()
            )
            return candidate.validatedOrNull()
        }
    }

    /**
     * Validates and sanitizes this command before routing. Returns null if malformed or unsafe.
     */
    fun validatedOrNull(): NeliVoiceCommand? {
        val cleanQuery = sanitizeQuery(query)
        val cleanId = sanitizeContentId(contentId)
        val safeDelta = seekDeltaMs.coerceIn(1_000L, MAX_SEEK_DELTA_MS)
        val safePos = seekPositionMs?.coerceAtLeast(0L)

        // Reject privileged/internal administrative targets from external commands
        if (cleanId.startsWith("admin_", ignoreCase = true) ||
            cleanQuery.contains("javascript:", ignoreCase = true) ||
            cleanQuery.contains("file://", ignoreCase = true)
        ) {
            return null
        }

        val resolvedSection = when (action) {
            NeliVoiceAction.OPEN_HOME -> NeliAppSection.HOME
            NeliVoiceAction.OPEN_LIVE_TV -> NeliAppSection.LIVE_TV
            NeliVoiceAction.OPEN_LIBRARY -> NeliAppSection.LIBRARY
            NeliVoiceAction.OPEN_DOWNLOADS -> NeliAppSection.DOWNLOADS
            NeliVoiceAction.OPEN_WATCH_HISTORY -> NeliAppSection.WATCH_HISTORY
            NeliVoiceAction.OPEN_ACCOUNT -> NeliAppSection.ACCOUNT
            NeliVoiceAction.OPEN_SETTINGS -> NeliAppSection.SETTINGS
            NeliVoiceAction.OPEN_MY_LIST -> NeliAppSection.MY_LIST
            NeliVoiceAction.OPEN_COMING_SOON -> NeliAppSection.COMING_SOON
            NeliVoiceAction.OPEN_SECTION -> section ?: return null
            else -> section
        }

        if ((action == NeliVoiceAction.GET_CONTENT_DETAILS || action == NeliVoiceAction.OPEN_CONTENT) &&
            cleanId.isBlank() && cleanQuery.isBlank()
        ) {
            return null
        }

        return copy(
            query = cleanQuery,
            contentId = cleanId,
            section = resolvedSection,
            seekDeltaMs = safeDelta,
            seekPositionMs = safePos
        )
    }
}

/**
 * Provider-agnostic adapter contract so future external AI assistants
 * (Amazon Alexa, Google Gemini, Apple Siri, Samsung Bixby, ChatGPT) can translate
 * provider payloads into validated [NeliVoiceCommand]s without changing core NeliPlay code.
 */
interface NeliVoiceProviderAdapter<TInput> {
    val providerId: String
    fun translate(input: TInput): NeliVoiceCommand?
}
