package com.example.voice

import android.app.SearchManager
import android.content.Intent
import android.provider.MediaStore
import com.example.data.NeliDeepLinkManager
import com.example.data.NeliDeepLinkRoute
import java.util.Locale

/**
 * Translates native Android voice intents (`MEDIA_PLAY_FROM_SEARCH`, `ACTION_SEARCH`,
 * `com.google.android.gms.actions.SEARCH_ACTION`, `neliplay://` and `https://neliplay.ai.studio/`
 * deep links) and natural-language spoken commands (English & Swahili) into validated
 * [NeliVoiceCommand]s.
 */
object NeliAndroidVoiceIntentAdapter : NeliVoiceProviderAdapter<Intent> {

    override val providerId: String = "android_native_assistant"

    const val ACTION_GMS_SEARCH = "com.google.android.gms.actions.SEARCH_ACTION"
    const val ACTION_MEDIA_PLAY_FROM_SEARCH = MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH
    const val ACTION_EXTERNAL_AI_COMMAND = "com.nelitv.app.ACTION_AI_COMMAND"

    private val WAKE_WORD_PREFIX_REGEX = Regex(
        """^(?:(?:hey|ok|okay)\s+)?(?:google|assistant|gemini|bixby|alexa|copilot|siri|neli|neliplay)[,\s]+""",
        RegexOption.IGNORE_CASE
    )
    private val APP_SUFFIX_REGEX = Regex(
        """\s+(?:on|in|with|using|from|kwenye|katika)\s+(?:neli\s*play|neli\s*tv|neliplay|nelitv)\s*[.!?]*$""",
        RegexOption.IGNORE_CASE
    )
    private val OPEN_APP_AND_PREFIX_REGEX = Regex(
        """^(?:open|launch|start|fungua)\s+(?:the\s+)?(?:neli\s*play|neli\s*tv|neliplay|nelitv)(?:\s+app)?\s+(?:and|then|na)\s+""",
        RegexOption.IGNORE_CASE
    )
    private val PLAY_FIRST_RESULT_REGEX = Regex(
        """(?:and\s+)?(?:play|watch|start)\s+(?:the\s+)?(?:first|top|1st)\s+(?:result|one|match|movie|series|episode|video|channel)\b""",
        RegexOption.IGNORE_CASE
    )
    private val SEEK_SECONDS_REGEX = Regex(
        """(\d{1,4})\s*(?:s|sec|secs|second|seconds|sekunde)\b""",
        RegexOption.IGNORE_CASE
    )
    private val SEEK_MINUTES_REGEX = Regex(
        """(\d{1,2})\s*(?:m|min|mins|minute|minutes|dakika)\b""",
        RegexOption.IGNORE_CASE
    )

    override fun translate(input: Intent): NeliVoiceCommand? {
        return translateIntent(input, isTelevision = false)
    }

    fun translateIntent(intent: Intent?, isTelevision: Boolean = false): NeliVoiceCommand? {
        if (intent == null) return null
        val source = if (isTelevision) NeliVoiceSource.ANDROID_TV_VOICE else NeliVoiceSource.ANDROID_ASSISTANT
        val action = intent.action.orEmpty()

        return when (action) {
            ACTION_EXTERNAL_AI_COMMAND,
            Intent.ACTION_VOICE_COMMAND -> {
                val explicitAction = intent.getStringExtra("action")
                    ?: intent.getStringExtra("neli_action")
                    ?: intent.getStringExtra("command_action")
                val query = extractSearchQueryFromIntent(intent)
                    .ifBlank { intent.getStringExtra("command").orEmpty().trim() }
                    .ifBlank { intent.getStringExtra("utterance").orEmpty().trim() }
                    .ifBlank { intent.getStringExtra("thing.name").orEmpty().trim() }
                    .ifBlank { intent.getStringExtra("name").orEmpty().trim() }
                val contentId = intent.getStringExtra("contentId")
                    ?: intent.getStringExtra("content_id")
                    ?: intent.getStringExtra("id")
                    ?: ""
                val sectionSlug = intent.getStringExtra("section")
                    ?: intent.getStringExtra("neliplay_feature")
                    ?: intent.getStringExtra("feature")
                    ?: ""
                val playFirst = intent.getBooleanExtra("playFirstResult", false)

                if (!explicitAction.isNullOrBlank()) {
                    NeliVoiceCommand.fromWireMap(
                        actionName = explicitAction,
                        query = query,
                        contentId = contentId,
                        sectionSlug = sectionSlug,
                        playFirstResult = playFirst,
                        source = NeliVoiceSource.EXTERNAL_AI_AGENT
                    )
                } else if (query.isNotBlank()) {
                    parseNaturalLanguageCommand(
                        rawUtterance = query,
                        defaultToPlay = false,
                        source = NeliVoiceSource.EXTERNAL_AI_AGENT
                    )
                } else if (sectionSlug.isNotBlank()) {
                    parseNaturalLanguageCommand(
                        rawUtterance = "open $sectionSlug",
                        defaultToPlay = false,
                        source = NeliVoiceSource.EXTERNAL_AI_AGENT
                    )
                } else {
                    NeliVoiceCommand(
                        action = NeliVoiceAction.OPEN_APP,
                        section = NeliAppSection.HOME,
                        source = NeliVoiceSource.EXTERNAL_AI_AGENT,
                        rawInput = action
                    ).validatedOrNull()
                }
            }

            ACTION_MEDIA_PLAY_FROM_SEARCH -> {
                val rawQuery = extractSearchQueryFromIntent(intent)
                val focus = intent.getStringExtra(MediaStore.EXTRA_MEDIA_FOCUS).orEmpty()
                val titleExtra = intent.getStringExtra(MediaStore.EXTRA_MEDIA_TITLE).orEmpty().trim()
                val genreExtra = intent.getStringExtra(MediaStore.EXTRA_MEDIA_GENRE).orEmpty().trim()
                val effectiveQuery = rawQuery.ifBlank { titleExtra }.ifBlank { genreExtra }
                if (effectiveQuery.isBlank()) {
                    return NeliVoiceCommand(
                        action = NeliVoiceAction.RESUME_PLAYBACK,
                        source = source,
                        rawInput = action
                    ).validatedOrNull()
                }
                // Check if the spoken phrase itself is a control or section command (e.g., "pause NeliPlay")
                val parsedNatural = parseNaturalLanguageCommand(
                    rawUtterance = effectiveQuery,
                    defaultToPlay = true,
                    source = source
                )
                if (parsedNatural != null) {
                    val hintType = inferContentTypeFromMediaFocus(focus)
                    val mergedType = if (parsedNatural.contentType == NeliVoiceContentType.ANY) {
                        hintType
                    } else {
                        parsedNatural.contentType
                    }
                    parsedNatural.copy(contentType = mergedType).validatedOrNull()
                } else {
                    NeliVoiceCommand(
                        action = NeliVoiceAction.PLAY_CONTENT,
                        query = effectiveQuery,
                        contentType = inferContentTypeFromMediaFocus(focus),
                        source = source,
                        rawInput = effectiveQuery
                    ).validatedOrNull()
                }
            }

            Intent.ACTION_SEARCH, ACTION_GMS_SEARCH -> {
                val rawQuery = extractSearchQueryFromIntent(intent)
                if (rawQuery.isBlank()) {
                    NeliVoiceCommand(
                        action = NeliVoiceAction.OPEN_SECTION,
                        section = NeliAppSection.SEARCH,
                        source = NeliVoiceSource.SYSTEM_SEARCH,
                        rawInput = action
                    ).validatedOrNull()
                } else {
                    parseNaturalLanguageCommand(
                        rawUtterance = rawQuery,
                        defaultToPlay = false,
                        source = NeliVoiceSource.SYSTEM_SEARCH
                    ) ?: NeliVoiceCommand(
                        action = NeliVoiceAction.SEARCH_CONTENT,
                        query = rawQuery,
                        source = NeliVoiceSource.SYSTEM_SEARCH,
                        rawInput = rawQuery
                    ).validatedOrNull()
                }
            }

            Intent.ACTION_VIEW -> {
                val appActionFeature = intent.getStringExtra("neliplay_feature")
                    ?.takeIf { it.isNotBlank() }
                    ?: intent.getStringExtra("feature")?.takeIf { it.isNotBlank() }
                if (!appActionFeature.isNullOrBlank()) {
                    val mappedSection = NeliAppSection.fromSlug(appActionFeature)
                    if (mappedSection != null) {
                        return buildSectionCommand(mappedSection, source, appActionFeature)
                    }
                    return parseNaturalLanguageCommand(
                        rawUtterance = appActionFeature,
                        defaultToPlay = false,
                        source = source
                    )
                }
                val rawUri = intent.data?.toString().orEmpty()
                if (rawUri.isBlank() || !NeliDeepLinkManager.isNeliPlayDeepLinkUri(rawUri)) {
                    null
                } else {
                    translateDeepLinkUri(rawUri)
                }
            }

            else -> {
                val appActionFeature = intent.getStringExtra("neliplay_feature")
                    ?.takeIf { it.isNotBlank() }
                    ?: intent.getStringExtra("feature")?.takeIf { it.isNotBlank() }
                if (!appActionFeature.isNullOrBlank()) {
                    parseNaturalLanguageCommand(
                        rawUtterance = "open $appActionFeature",
                        defaultToPlay = false,
                        source = source
                    )
                } else {
                    null
                }
            }
        }
    }

    private fun buildSectionCommand(
        mappedSection: NeliAppSection,
        source: NeliVoiceSource,
        rawInput: String
    ): NeliVoiceCommand? {
        val mappedAction = when (mappedSection) {
            NeliAppSection.HOME -> NeliVoiceAction.OPEN_HOME
            NeliAppSection.LIVE_TV -> NeliVoiceAction.OPEN_LIVE_TV
            NeliAppSection.LIBRARY -> NeliVoiceAction.OPEN_LIBRARY
            NeliAppSection.DOWNLOADS -> NeliVoiceAction.OPEN_DOWNLOADS
            NeliAppSection.WATCH_HISTORY -> NeliVoiceAction.OPEN_WATCH_HISTORY
            NeliAppSection.ACCOUNT -> NeliVoiceAction.OPEN_ACCOUNT
            NeliAppSection.SETTINGS -> NeliVoiceAction.OPEN_SETTINGS
            NeliAppSection.MY_LIST -> NeliVoiceAction.OPEN_MY_LIST
            NeliAppSection.COMING_SOON -> NeliVoiceAction.OPEN_COMING_SOON
            else -> NeliVoiceAction.OPEN_SECTION
        }
        return NeliVoiceCommand(
            action = mappedAction,
            section = mappedSection,
            source = source,
            rawInput = rawInput
        ).validatedOrNull()
    }

    /**
     * Converts any NeliPlay custom scheme (`neliplay://...`) or App Link (`https://neliplay.ai.studio/...`)
     * into a validated [NeliVoiceCommand].
     */
    fun translateDeepLinkUri(rawUri: String?): NeliVoiceCommand? {
        val route = NeliDeepLinkManager.parseUri(rawUri) ?: return null
        val uriLower = rawUri.orEmpty().lowercase(Locale.US)
        return when (route) {
            is NeliDeepLinkRoute.Home -> NeliVoiceCommand(
                action = NeliVoiceAction.OPEN_HOME,
                section = NeliAppSection.HOME,
                source = NeliVoiceSource.DEEP_LINK,
                rawInput = rawUri.orEmpty()
            ).validatedOrNull()

            is NeliDeepLinkRoute.Search -> NeliVoiceCommand(
                action = NeliVoiceAction.SEARCH_CONTENT,
                query = route.query,
                section = NeliAppSection.SEARCH,
                source = NeliVoiceSource.DEEP_LINK,
                rawInput = rawUri.orEmpty()
            ).validatedOrNull()

            is NeliDeepLinkRoute.Section -> {
                val mappedSection = NeliAppSection.fromSlug(route.sectionSlug) ?: NeliAppSection.HOME
                buildSectionCommand(mappedSection, NeliVoiceSource.DEEP_LINK, rawUri.orEmpty())
            }

            is NeliDeepLinkRoute.AiAction -> {
                if (route.actionName.equals("NATURAL_COMMAND", ignoreCase = true)) {
                    parseNaturalLanguageCommand(
                        rawUtterance = route.query,
                        defaultToPlay = false,
                        source = NeliVoiceSource.EXTERNAL_AI_AGENT
                    )
                } else {
                    NeliVoiceCommand.fromWireMap(
                        actionName = route.actionName,
                        query = route.query,
                        contentId = route.contentId,
                        sectionSlug = route.section,
                        source = NeliVoiceSource.EXTERNAL_AI_AGENT
                    ) ?: parseNaturalLanguageCommand(
                        rawUtterance = "${route.actionName.replace('-', ' ')} ${route.query}".trim(),
                        defaultToPlay = false,
                        source = NeliVoiceSource.EXTERNAL_AI_AGENT
                    )
                }
            }

            is NeliDeepLinkRoute.CatalogTab -> {
                val mappedSection = NeliAppSection.fromSlug(route.tabSlug) ?: NeliAppSection.HOME
                val action = if (mappedSection == NeliAppSection.LIVE_TV) {
                    NeliVoiceAction.OPEN_LIVE_TV
                } else {
                    NeliVoiceAction.OPEN_SECTION
                }
                NeliVoiceCommand(
                    action = action,
                    section = mappedSection,
                    source = NeliVoiceSource.DEEP_LINK,
                    rawInput = rawUri.orEmpty()
                ).validatedOrNull()
            }

            is NeliDeepLinkRoute.Live -> NeliVoiceCommand(
                action = NeliVoiceAction.PLAY_CONTENT,
                contentId = route.token,
                query = route.token,
                contentType = NeliVoiceContentType.LIVE_TV,
                source = NeliVoiceSource.DEEP_LINK,
                rawInput = rawUri.orEmpty()
            ).validatedOrNull()

            is NeliDeepLinkRoute.Watch -> {
                val wantsDirectPlay = uriLower.startsWith("neliplay://play/") ||
                    uriLower.contains("/play/")
                NeliVoiceCommand(
                    action = if (wantsDirectPlay) NeliVoiceAction.PLAY_CONTENT else NeliVoiceAction.OPEN_CONTENT,
                    contentId = route.token,
                    query = route.fallbackTitle.orEmpty(),
                    source = NeliVoiceSource.DEEP_LINK,
                    rawInput = rawUri.orEmpty()
                ).validatedOrNull()
            }

            is NeliDeepLinkRoute.Filter -> NeliVoiceCommand(
                action = NeliVoiceAction.SEARCH_CONTENT,
                query = route.value.replace('-', ' '),
                source = NeliVoiceSource.DEEP_LINK,
                rawInput = rawUri.orEmpty()
            ).validatedOrNull()
        }
    }

    /**
     * Parses natural-language voice commands (English & Swahili) into structured [NeliVoiceCommand]s.
     * Supports all core commands such as:
     * - "Hey Google, open NeliPlay."
     * - "Open NeliPlay and search for Spider-Man."
     * - "Play Spider-Man on NeliPlay."
     * - "Find the latest action movies on NeliPlay."
     * - "Search for Swahili movies."
     * - "Open Live TV on NeliPlay."
     * - "Play the next episode."
     * - "Pause NeliPlay." / "Resume my movie."
     * - "Search for comedy series and play the first result."
     */
    fun parseNaturalLanguageCommand(
        rawUtterance: String?,
        defaultToPlay: Boolean = false,
        source: NeliVoiceSource = NeliVoiceSource.ANDROID_ASSISTANT
    ): NeliVoiceCommand? {
        val sanitized = NeliVoiceCommand.sanitizeQuery(rawUtterance)
        if (sanitized.isBlank()) return null

        var text = sanitized
            .replace(WAKE_WORD_PREFIX_REGEX, "")
            .replace(OPEN_APP_AND_PREFIX_REGEX, "")
            .replace(APP_SUFFIX_REGEX, "")
            .trim()
            .trimEnd('.', '!', '?')
            .trim()

        if (text.isBlank()) {
            return NeliVoiceCommand(
                action = NeliVoiceAction.OPEN_APP,
                section = NeliAppSection.HOME,
                source = source,
                rawInput = sanitized
            ).validatedOrNull()
        }

        val lower = text.lowercase(Locale.US)

        // 1. Playback transport controls
        if (lower in setOf("pause", "pause playback", "pause video", "pause movie", "pause neliplay", "pause neli tv", "simamisha", "pumzisha") ||
            lower.startsWith("pause ")
        ) {
            return NeliVoiceCommand(
                action = NeliVoiceAction.PAUSE_PLAYBACK,
                source = source,
                rawInput = sanitized
            ).validatedOrNull()
        }

        if (lower in setOf(
                "resume", "resume playback", "resume movie", "resume my movie", "resume video",
                "resume series", "resume neliplay", "continue", "continue watching", "unpause", "endelea"
            ) || lower.startsWith("resume ")
        ) {
            return NeliVoiceCommand(
                action = NeliVoiceAction.RESUME_PLAYBACK,
                source = source,
                rawInput = sanitized
            ).validatedOrNull()
        }

        if (lower in setOf("stop", "stop playback", "stop video", "stop movie", "stop neliplay", "close player", "exit player", "funga video")) {
            return NeliVoiceCommand(
                action = NeliVoiceAction.STOP_PLAYBACK,
                source = source,
                rawInput = sanitized
            ).validatedOrNull()
        }

        if (lower.contains("next episode") || lower in setOf("next", "skip episode", "play next", "play the next episode", "sehemu inayofuata")) {
            return NeliVoiceCommand(
                action = NeliVoiceAction.NEXT_EPISODE,
                source = source,
                rawInput = sanitized
            ).validatedOrNull()
        }

        if (lower.contains("previous episode") || lower in setOf("previous", "play previous", "play the previous episode", "last episode", "sehemu iliyopita")) {
            return NeliVoiceCommand(
                action = NeliVoiceAction.PREVIOUS_EPISODE,
                source = source,
                rawInput = sanitized
            ).validatedOrNull()
        }

        if (lower.startsWith("seek forward") || lower.startsWith("fast forward") ||
            lower.startsWith("skip forward") || lower.startsWith("skip ahead") ||
            lower.startsWith("forward ") || lower == "forward"
        ) {
            return NeliVoiceCommand(
                action = NeliVoiceAction.SEEK_FORWARD,
                seekDeltaMs = extractSeekDeltaMs(lower),
                source = source,
                rawInput = sanitized
            ).validatedOrNull()
        }

        if (lower.startsWith("seek backward") || lower.startsWith("seek back") ||
            lower.startsWith("rewind") || lower.startsWith("skip back") ||
            lower.startsWith("go back ") || lower == "rewind"
        ) {
            return NeliVoiceCommand(
                action = NeliVoiceAction.SEEK_BACKWARD,
                seekDeltaMs = extractSeekDeltaMs(lower),
                source = source,
                rawInput = sanitized
            ).validatedOrNull()
        }

        // 1b. Audio, volume & language controls
        if (lower in setOf("mute", "mute audio", "mute sound", "mute volume", "silence", "zima sauti", "nyamazisha")) {
            return NeliVoiceCommand(action = NeliVoiceAction.MUTE_AUDIO, source = source, rawInput = sanitized).validatedOrNull()
        }
        if (lower in setOf("unmute", "unmute audio", "unmute sound", "restore sound", "washa sauti", "rudisha sauti")) {
            return NeliVoiceCommand(action = NeliVoiceAction.UNMUTE_AUDIO, source = source, rawInput = sanitized).validatedOrNull()
        }
        if (lower in setOf("volume up", "turn up volume", "increase volume", "louder", "ongeza sauti", "pandisha sauti")) {
            return NeliVoiceCommand(action = NeliVoiceAction.VOLUME_UP, source = source, rawInput = sanitized).validatedOrNull()
        }
        if (lower in setOf("volume down", "turn down volume", "decrease volume", "quieter", "lower volume", "punguza sauti", "shusha sauti")) {
            return NeliVoiceCommand(action = NeliVoiceAction.VOLUME_DOWN, source = source, rawInput = sanitized).validatedOrNull()
        }
        val audioLangMatch = Regex(
            """^(?:switch|change|set|badili)\s+(?:audio|language|lugha)(?:\s+(?:to|kwenda))?\s+(swahili|kiswahili|english|kiingereza|sw|en)$""",
            RegexOption.IGNORE_CASE
        ).find(text)
        if (audioLangMatch != null) {
            val langToken = audioLangMatch.groupValues[1].lowercase(Locale.US)
            val langCode = if (langToken.startsWith("en") || langToken.startsWith("kiing")) "en" else "sw"
            return NeliVoiceCommand(
                action = NeliVoiceAction.SWITCH_AUDIO_LANGUAGE,
                query = langCode,
                source = source,
                rawInput = sanitized
            ).validatedOrNull()
        }

        // 1c. Download management (delete all, delete specific downloaded movie/series, download, play offline)
        if (lower in setOf(
                "delete all downloads", "remove all downloads", "clear all downloads", "clear downloads",
                "delete downloaded movies", "delete all downloaded movies",
                "futa downloads zote", "futa vipakuliwa vyote", "ondoa downloads zote"
            )
        ) {
            return NeliVoiceCommand(
                action = NeliVoiceAction.DELETE_ALL_DOWNLOADS,
                source = source,
                rawInput = sanitized
            ).validatedOrNull()
        }

        val deleteDownloadRegex = Regex(
            """^(?:delete|remove|erase|futa|ondoa)\s+(?:the\s+)?(?:downloaded\s+|offline\s+)?(?:movie\s+|series\s+|episode\s+|video\s+|download\s+|filamu\s+|tamthilia\s+)?(.+?)(?:\s+(?:from\s+)?(?:my\s+)?(?:downloads|offline|vipakuliwa))?$""",
            RegexOption.IGNORE_CASE
        )
        if (lower.startsWith("delete ") || lower.startsWith("remove ") || lower.startsWith("erase ") ||
            lower.startsWith("futa ") || lower.startsWith("ondoa ")
        ) {
            // Clear watch history check first
            if (lower.contains("history") || lower.contains("historia")) {
                return NeliVoiceCommand(
                    action = NeliVoiceAction.CLEAR_WATCH_HISTORY,
                    source = source,
                    rawInput = sanitized
                ).validatedOrNull()
            }
            // Remove from watchlist / my list check
            if (lower.contains("watchlist") || lower.contains("my list") || lower.contains("saved") || lower.contains("orodha")) {
                val target = text
                    .replace(Regex("""^(?:delete|remove|futa|ondoa)\s+""", RegexOption.IGNORE_CASE), "")
                    .replace(Regex("""\s+(?:from\s+|kwenye\s+)?(?:my\s+)?(?:watchlist|my\s+list|saved|orodha).*$""", RegexOption.IGNORE_CASE), "")
                    .trim()
                if (target.isNotBlank()) {
                    return NeliVoiceCommand(
                        action = NeliVoiceAction.REMOVE_FROM_WATCHLIST,
                        query = target,
                        source = source,
                        rawInput = sanitized
                    ).validatedOrNull()
                }
            }
            val delMatch = deleteDownloadRegex.find(text)
            val targetTitle = delMatch?.groupValues?.getOrNull(1)?.trim().orEmpty()
            if (targetTitle.isNotBlank()) {
                return NeliVoiceCommand(
                    action = NeliVoiceAction.DELETE_DOWNLOAD,
                    query = targetTitle,
                    source = source,
                    rawInput = sanitized
                ).validatedOrNull()
            }
        }

        if (lower in setOf("clear watch history", "clear history", "reset watch history", "futa historia", "futa historia ya kuangalia")) {
            return NeliVoiceCommand(
                action = NeliVoiceAction.CLEAR_WATCH_HISTORY,
                source = source,
                rawInput = sanitized
            ).validatedOrNull()
        }

        val downloadMatch = Regex(
            """^(?:download|pakua)\s+(?:the\s+)?(?:movie\s+|series\s+|episode\s+|filamu\s+|tamthilia\s+)?(.+)$""",
            RegexOption.IGNORE_CASE
        ).find(text)
        if (downloadMatch != null) {
            val target = downloadMatch.groupValues[1].trim()
            if (target.isNotBlank()) {
                return NeliVoiceCommand(
                    action = NeliVoiceAction.DOWNLOAD_CONTENT,
                    query = target,
                    source = source,
                    rawInput = sanitized
                ).validatedOrNull()
            }
        }

        val playOfflineMatch = Regex(
            """^(?:play|watch|cheza|angalia)\s+(?:the\s+)?(?:downloaded|offline)\s+(?:movie\s+|series\s+|episode\s+|video\s+|filamu\s+)?(.+)$""",
            RegexOption.IGNORE_CASE
        ).find(text)
        if (playOfflineMatch != null) {
            val target = playOfflineMatch.groupValues[1].trim()
            if (target.isNotBlank()) {
                return NeliVoiceCommand(
                    action = NeliVoiceAction.PLAY_DOWNLOADED,
                    query = target,
                    source = source,
                    rawInput = sanitized
                ).validatedOrNull()
            }
        }

        // 1d. Watchlist & Coming Soon reminder commands
        val addWatchlistMatch = Regex(
            """^(?:add|save|hifadhi|ongeza)\s+(.+?)\s+(?:to|kwenye)\s+(?:my\s+)?(?:watchlist|my\s+list|library|favorites|orodha)$""",
            RegexOption.IGNORE_CASE
        ).find(text)
        if (addWatchlistMatch != null) {
            val target = addWatchlistMatch.groupValues[1].trim()
            if (target.isNotBlank()) {
                return NeliVoiceCommand(
                    action = NeliVoiceAction.ADD_TO_WATCHLIST,
                    query = target,
                    source = source,
                    rawInput = sanitized
                ).validatedOrNull()
            }
        }

        val remindMatch = Regex(
            """^(?:remind\s+me(?:\s+(?:about|for|when))?|set\s+(?:a\s+)?reminder(?:\s+for)?|nikumbushe(?:\s+kuhusu)?)\s+(.+)$""",
            RegexOption.IGNORE_CASE
        ).find(text)
        if (remindMatch != null) {
            val target = remindMatch.groupValues[1].trim()
            if (target.isNotBlank()) {
                return NeliVoiceCommand(
                    action = NeliVoiceAction.SET_REMINDER,
                    query = target,
                    source = source,
                    rawInput = sanitized
                ).validatedOrNull()
            }
        }

        // 2. Open app or section commands
        if (lower in setOf("open neliplay", "launch neliplay", "start neliplay", "open neli tv", "fungua neliplay")) {
            return NeliVoiceCommand(
                action = NeliVoiceAction.OPEN_APP,
                section = NeliAppSection.HOME,
                source = source,
                rawInput = sanitized
            ).validatedOrNull()
        }

        val openPrefixMatch = Regex("""^(?:open|go to|show|navigate to|switch to|fungua)\s+(?:my\s+|the\s+)?(.+)$""", RegexOption.IGNORE_CASE)
            .find(text)
        if (openPrefixMatch != null) {
            val target = openPrefixMatch.groupValues[1].trim()
            val mappedSection = NeliAppSection.fromSlug(target)
            if (mappedSection != null) {
                return buildSectionCommand(mappedSection, source, sanitized)
            }
        }

        // 3. Play-first-result compound search commands (e.g. "Search for comedy series and play the first result")
        val wantsFirstResult = PLAY_FIRST_RESULT_REGEX.containsMatchIn(text)
        if (wantsFirstResult) {
            text = text.replace(PLAY_FIRST_RESULT_REGEX, "").trim().trimEnd(',', ' ').trim()
        }

        // 4. Explicit Search / Find vs Play / Watch intent detection
        val searchRegex = Regex(
            """^(?:search(?:\s+for)?|find(?:\s+me)?|look\s+for|browse|show\s+me|tafuta)\s+(.+)$""",
            RegexOption.IGNORE_CASE
        )
        val playRegex = Regex(
            """^(?:play|watch|stream|start\s+playing|put\s+on|cheza|angalia)\s+(.+)$""",
            RegexOption.IGNORE_CASE
        )

        val searchMatch = searchRegex.find(text)
        val playMatch = playRegex.find(text)

        val rawTopic = when {
            searchMatch != null -> searchMatch.groupValues[1].trim()
            playMatch != null -> playMatch.groupValues[1].trim()
            else -> text
        }

        val detectedType = inferContentTypeFromPhrase(rawTopic)
        val cleanedTopic = cleanSearchTopicPhrase(rawTopic, detectedType)
        val finalAction = when {
            wantsFirstResult -> NeliVoiceAction.PLAY_CONTENT
            playMatch != null -> NeliVoiceAction.PLAY_CONTENT
            searchMatch != null -> NeliVoiceAction.SEARCH_CONTENT
            defaultToPlay -> NeliVoiceAction.PLAY_CONTENT
            else -> NeliVoiceAction.SEARCH_CONTENT
        }

        return NeliVoiceCommand(
            action = finalAction,
            query = cleanedTopic.ifBlank { rawTopic },
            contentType = detectedType,
            playFirstResult = wantsFirstResult,
            source = source,
            rawInput = sanitized
        ).validatedOrNull()
    }

    private fun extractSearchQueryFromIntent(intent: Intent): String {
        return listOf(
            intent.getStringExtra(SearchManager.QUERY),
            intent.getStringExtra("query"),
            intent.getStringExtra(MediaStore.EXTRA_MEDIA_TITLE),
            intent.getStringExtra(Intent.EXTRA_TEXT)
        ).firstOrNull { !it.isNullOrBlank() }?.trim().orEmpty()
    }

    private fun extractSeekDeltaMs(lowerPhrase: String): Long {
        SEEK_MINUTES_REGEX.find(lowerPhrase)?.groupValues?.getOrNull(1)?.toLongOrNull()?.let { mins ->
            return (mins * 60_000L).coerceIn(1_000L, NeliVoiceCommand.MAX_SEEK_DELTA_MS)
        }
        SEEK_SECONDS_REGEX.find(lowerPhrase)?.groupValues?.getOrNull(1)?.toLongOrNull()?.let { secs ->
            return (secs * 1_000L).coerceIn(1_000L, NeliVoiceCommand.MAX_SEEK_DELTA_MS)
        }
        return NeliVoiceCommand.DEFAULT_SEEK_DELTA_MS
    }

    private fun inferContentTypeFromMediaFocus(focus: String): NeliVoiceContentType {
        val f = focus.lowercase(Locale.US)
        return when {
            f.contains("movie") -> NeliVoiceContentType.MOVIE
            f.contains("tvshow") || f.contains("series") || f.contains("season") -> NeliVoiceContentType.SERIES
            f.contains("episode") -> NeliVoiceContentType.EPISODE
            f.contains("channel") || f.contains("live") -> NeliVoiceContentType.LIVE_TV
            else -> NeliVoiceContentType.ANY
        }
    }

    private fun inferContentTypeFromPhrase(phrase: String): NeliVoiceContentType {
        val p = phrase.lowercase(Locale.US)
        return when {
            p.contains("midnight") || p.contains("18+") -> NeliVoiceContentType.MIDNIGHT
            p.contains("short tv") || p.contains("short drama") || p.contains("shorts") -> NeliVoiceContentType.SHORT_TV
            p.contains("live tv") || p.contains("live channel") || p.contains("channel") ||
                p.contains("azam sport") || p.contains("azam one") || p.contains("azam two") ||
                p.contains("sinema zetu") || p.contains("super sport") || p.contains("epl league") -> NeliVoiceContentType.LIVE_TV
            p.contains("episode") -> NeliVoiceContentType.EPISODE
            p.contains("series") || p.contains("tv show") || p.contains("shows") || p.contains("tamthilia") -> NeliVoiceContentType.SERIES
            p.contains("movie") || p.contains("movies") || p.contains("film") || p.contains("films") || p.contains("filamu") -> NeliVoiceContentType.MOVIE
            else -> NeliVoiceContentType.ANY
        }
    }

    private fun cleanSearchTopicPhrase(rawTopic: String, contentType: NeliVoiceContentType): String {
        var cleaned = rawTopic
            .replace(Regex("""^(?:the\s+)?(?:latest|new|newest|popular|trending|top|best|recent)\s+""", RegexOption.IGNORE_CASE), "")
            .trim()
        if (contentType == NeliVoiceContentType.MOVIE) {
            val withoutWord = cleaned.replace(Regex("""\b(?:movies?|films?|filamu)\b""", RegexOption.IGNORE_CASE), "").trim()
            if (withoutWord.isNotBlank()) cleaned = withoutWord
        } else if (contentType == NeliVoiceContentType.SERIES) {
            val withoutWord = cleaned.replace(Regex("""\b(?:tv\s+shows?|shows?|series|tamthilia)\b""", RegexOption.IGNORE_CASE), "").trim()
            if (withoutWord.isNotBlank()) cleaned = withoutWord
        } else if (contentType == NeliVoiceContentType.LIVE_TV) {
            val withoutWord = cleaned.replace(Regex("""\b(?:live\s+tv|live\s+channel|channel)\b""", RegexOption.IGNORE_CASE), "").trim()
            if (withoutWord.isNotBlank()) cleaned = withoutWord
        }
        return cleaned.replace(Regex("\\s+"), " ").trim()
    }
}
