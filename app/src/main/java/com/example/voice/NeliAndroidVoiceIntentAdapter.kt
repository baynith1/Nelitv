package com.example.voice

import android.app.SearchManager
import android.content.Intent
import android.os.Bundle
import android.provider.MediaStore
import com.example.data.NeliDeepLinkManager
import com.example.data.NeliDeepLinkRoute
import java.util.Locale

/**
 * Translates native Android voice intents (`MEDIA_PLAY_FROM_SEARCH`, `ACTION_SEARCH`,
 * `com.google.android.gms.actions.SEARCH_ACTION`, Samsung Bixby actions, `ACTION_VOICE_COMMAND`,
 * `com.nelitv.app.ACTION_AI_COMMAND`, Android Direct Actions, `neliplay://` and
 * `https://neliplay.ai.studio/` deep links) and natural-language spoken commands (English & Swahili)
 * from Google Assistant, Gemini, Samsung Bixby, Apple Siri, Amazon Alexa, ChatGPT, Claude,
 * Microsoft Copilot, and Perplexity into validated [NeliVoiceCommand]s.
 */
object NeliAndroidVoiceIntentAdapter : NeliVoiceProviderAdapter<Intent> {

    override val providerId: String = "universal_external_ai_assistant"

    const val ACTION_GMS_SEARCH = "com.google.android.gms.actions.SEARCH_ACTION"
    const val ACTION_MEDIA_PLAY_FROM_SEARCH = MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH
    const val ACTION_EXTERNAL_AI_COMMAND = "com.nelitv.app.ACTION_AI_COMMAND"
    const val ACTION_BIXBY_ACTION = "com.samsung.android.bixby.intent.action.BIXBY_ACTION"
    const val ACTION_BIXBY_PERFORM = "com.samsung.android.bixby.action.PERFORM_ACTION"

    private val WAKE_WORD_PREFIX_REGEX = Regex(
        """^(?:(?:hey|ok|okay|hi)\s+)?(?:google|assistant|gemini|bixby|alexa|copilot|siri|chatgpt|chat\s*gpt|gpt|openai|claude|anthropic|perplexity|grok|meta\s+ai|deepseek|neliplay|nelitv|neli)[,\s]+""",
        RegexOption.IGNORE_CASE
    )
    private val APP_SUFFIX_REGEX = Regex(
        """\s+(?:on|in|with|using|from|to|into|kwenye|katika)\s+(?:neli\s*play|neli\s*tv|neliplay|nelitv)\s*[.!?]*$""",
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

    /**
     * Translates an Android API 29+ Direct Action (`onPerformDirectAction`) from Google Assistant,
     * Gemini, or Samsung Bixby into a validated [NeliVoiceCommand].
     */
    fun translateDirectAction(actionId: String?, arguments: Bundle?): NeliVoiceCommand? {
        val cleanId = actionId?.trim().orEmpty()
        if (cleanId.isEmpty()) return null
        val query = listOf(
            arguments?.getString("query"),
            arguments?.getString("q"),
            arguments?.getString("title"),
            arguments?.getString("utterance"),
            arguments?.getString("email")
        ).firstOrNull { !it.isNullOrBlank() }?.trim().orEmpty()
        val contentId = arguments?.getString("contentId")
            ?: arguments?.getString("content_id")
            ?: arguments?.getString("id")
            ?: ""
        val section = arguments?.getString("section")
            ?: arguments?.getString("feature")
            ?: ""
        val source = NeliVoiceSource.fromProviderName(
            arguments?.getString("assistant") ?: arguments?.getString("provider")
        ) ?: NeliVoiceSource.DIRECT_ACTION

        if (cleanId.equals("natural_command", ignoreCase = true) ||
            cleanId.equals("voice_command", ignoreCase = true)
        ) {
            return parseNaturalLanguageCommand(
                rawUtterance = query,
                defaultToPlay = false,
                source = source
            )
        }
        return NeliVoiceCommand.fromWireMap(
            actionName = cleanId,
            query = query,
            contentId = contentId,
            sectionSlug = section,
            playFirstResult = arguments?.getBoolean("playFirstResult", false) == true,
            source = source
        ) ?: parseNaturalLanguageCommand(
            rawUtterance = "${cleanId.replace('_', ' ').replace('-', ' ')} $query".trim(),
            defaultToPlay = false,
            source = source
        )
    }

    fun isSupportedExternalAiAction(action: String?): Boolean {
        return action == ACTION_EXTERNAL_AI_COMMAND ||
            action == ACTION_BIXBY_ACTION ||
            action == ACTION_BIXBY_PERFORM ||
            action == Intent.ACTION_VOICE_COMMAND ||
            action == ACTION_MEDIA_PLAY_FROM_SEARCH ||
            action == Intent.ACTION_SEARCH ||
            action == ACTION_GMS_SEARCH
    }

    private fun detectSourceFromIntent(intent: Intent, isTelevision: Boolean): NeliVoiceSource {
        val explicitProvider = intent.getStringExtra("assistant")
            ?: intent.getStringExtra("provider")
            ?: intent.getStringExtra("source")
            ?: intent.getStringExtra("ai_provider")
        NeliVoiceSource.fromProviderName(explicitProvider)?.let { return it }

        val action = intent.action.orEmpty()
        if (action == ACTION_BIXBY_ACTION || action == ACTION_BIXBY_PERFORM ||
            action.contains("bixby", ignoreCase = true)
        ) {
            return NeliVoiceSource.SAMSUNG_BIXBY
        }
        val rawText = extractSearchQueryFromIntent(intent)
            .ifBlank { intent.getStringExtra("command").orEmpty() }
            .ifBlank { intent.getStringExtra("utterance").orEmpty() }
        detectSourceFromUtterance(rawText)?.let { return it }

        return if (isTelevision) NeliVoiceSource.ANDROID_TV_VOICE else NeliVoiceSource.ANDROID_ASSISTANT
    }

    private fun detectSourceFromUtterance(raw: String?): NeliVoiceSource? {
        val lower = raw?.trim()?.lowercase(Locale.US)?.replace(Regex("""[,:!?]+"""), " ")?.replace(Regex("""\s+"""), " ")?.trim().orEmpty()
        if (lower.isEmpty()) return null
        return when {
            lower.startsWith("hey bixby") || lower.startsWith("hi bixby") || lower.startsWith("ok bixby") || lower.startsWith("bixby ") -> NeliVoiceSource.SAMSUNG_BIXBY
            lower.startsWith("hey gemini") || lower.startsWith("hi gemini") || lower.startsWith("ok gemini") || lower.startsWith("okay gemini") || lower.startsWith("gemini ") -> NeliVoiceSource.GEMINI
            lower.startsWith("hey siri") || lower.startsWith("hi siri") || lower.startsWith("siri ") -> NeliVoiceSource.APPLE_SIRI
            lower.startsWith("hey alexa") || lower.startsWith("hi alexa") || lower.startsWith("alexa ") -> NeliVoiceSource.AMAZON_ALEXA
            lower.startsWith("hey chatgpt") || lower.startsWith("hi chatgpt") || lower.startsWith("chatgpt ") || lower.startsWith("chat gpt ") -> NeliVoiceSource.CHATGPT
            lower.startsWith("hey claude") || lower.startsWith("hi claude") || lower.startsWith("claude ") -> NeliVoiceSource.CLAUDE
            lower.startsWith("hey copilot") || lower.startsWith("hi copilot") || lower.startsWith("copilot ") -> NeliVoiceSource.COPILOT
            lower.startsWith("hey perplexity") || lower.startsWith("hi perplexity") || lower.startsWith("perplexity ") -> NeliVoiceSource.PERPLEXITY
            lower.startsWith("hey google") || lower.startsWith("ok google") || lower.startsWith("okay google") -> NeliVoiceSource.GOOGLE_ASSISTANT
            else -> null
        }
    }

    fun translateIntent(intent: Intent?, isTelevision: Boolean = false): NeliVoiceCommand? {
        if (intent == null) return null
        val source = detectSourceFromIntent(intent, isTelevision)
        val action = intent.action.orEmpty()

        return when (action) {
            ACTION_EXTERNAL_AI_COMMAND,
            ACTION_BIXBY_ACTION,
            ACTION_BIXBY_PERFORM,
            Intent.ACTION_VOICE_COMMAND -> {
                val explicitAction = intent.getStringExtra("action")
                    ?: intent.getStringExtra("neli_action")
                    ?: intent.getStringExtra("command_action")
                    ?: intent.getStringExtra("bixby_action")
                val query = extractSearchQueryFromIntent(intent)
                    .ifBlank { intent.getStringExtra("command").orEmpty().trim() }
                    .ifBlank { intent.getStringExtra("utterance").orEmpty().trim() }
                    .ifBlank { intent.getStringExtra("bixby_utterance").orEmpty().trim() }
                    .ifBlank { intent.getStringExtra("thing.name").orEmpty().trim() }
                    .ifBlank { intent.getStringExtra("name").orEmpty().trim() }
                    .ifBlank { intent.getStringExtra("email").orEmpty().trim() }
                val contentId = intent.getStringExtra("contentId")
                    ?: intent.getStringExtra("content_id")
                    ?: intent.getStringExtra("id")
                    ?: ""
                val sectionSlug = intent.getStringExtra("section")
                    ?: intent.getStringExtra("neliplay_feature")
                    ?: intent.getStringExtra("feature")
                    ?: ""
                val playFirst = intent.getBooleanExtra("playFirstResult", false)
                val agentSource = if (source == NeliVoiceSource.ANDROID_ASSISTANT) {
                    NeliVoiceSource.EXTERNAL_AI_AGENT
                } else {
                    source
                }

                if (!explicitAction.isNullOrBlank()) {
                    NeliVoiceCommand.fromWireMap(
                        actionName = explicitAction,
                        query = query,
                        contentId = contentId,
                        sectionSlug = sectionSlug,
                        playFirstResult = playFirst,
                        source = agentSource
                    )
                } else if (query.isNotBlank()) {
                    parseNaturalLanguageCommand(
                        rawUtterance = query,
                        defaultToPlay = false,
                        source = agentSource
                    )
                } else if (sectionSlug.isNotBlank()) {
                    parseNaturalLanguageCommand(
                        rawUtterance = "open $sectionSlug",
                        defaultToPlay = false,
                        source = agentSource
                    )
                } else {
                    NeliVoiceCommand(
                        action = NeliVoiceAction.OPEN_APP,
                        section = NeliAppSection.HOME,
                        source = agentSource,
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
            NeliAppSection.PREMIUM -> NeliVoiceAction.OPEN_PREMIUM
            NeliAppSection.SIGN_IN -> NeliVoiceAction.SIGN_IN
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
        val uriSource = when {
            uriLower.startsWith("neliplay://bixby") || uriLower.contains("/bixby/") -> NeliVoiceSource.SAMSUNG_BIXBY
            uriLower.startsWith("neliplay://siri") || uriLower.contains("/siri/") -> NeliVoiceSource.APPLE_SIRI
            uriLower.startsWith("neliplay://gemini") || uriLower.contains("/gemini/") -> NeliVoiceSource.GEMINI
            uriLower.startsWith("neliplay://alexa") || uriLower.contains("/alexa/") -> NeliVoiceSource.AMAZON_ALEXA
            uriLower.startsWith("neliplay://chatgpt") || uriLower.contains("/chatgpt/") -> NeliVoiceSource.CHATGPT
            uriLower.startsWith("neliplay://claude") || uriLower.contains("/claude/") -> NeliVoiceSource.CLAUDE
            uriLower.startsWith("neliplay://copilot") || uriLower.contains("/copilot/") -> NeliVoiceSource.COPILOT
            uriLower.startsWith("neliplay://perplexity") || uriLower.contains("/perplexity/") -> NeliVoiceSource.PERPLEXITY
            else -> NeliVoiceSource.EXTERNAL_AI_AGENT
        }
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
                        source = uriSource
                    )
                } else {
                    val seekMs = route.query.toLongOrNull()?.takeIf { it > 0L }?.let { it * 1_000L }
                        ?: NeliVoiceCommand.DEFAULT_SEEK_DELTA_MS
                    NeliVoiceCommand.fromWireMap(
                        actionName = route.actionName,
                        query = route.query,
                        contentId = route.contentId,
                        sectionSlug = route.section,
                        seekDeltaMs = seekMs,
                        source = uriSource
                    ) ?: parseNaturalLanguageCommand(
                        rawUtterance = "${route.actionName.replace('-', ' ')} ${route.query}".trim(),
                        defaultToPlay = false,
                        source = uriSource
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

        val effectiveSource = detectSourceFromUtterance(sanitized) ?: source
        val lower = text.lowercase(Locale.US)

        // 0. Authentication, Sign-In, Sign-Up, Sign-Out, Premium & Back Navigation commands
        if (lower in setOf(
                "sign in with google", "log in with google", "login with google", "continue with google",
                "google sign in", "google login", "sign me in with google", "log me in with google",
                "ingia kwa google", "ingia na google"
            ) || (lower.contains("google") && (lower.contains("sign in") || lower.contains("log in") || lower.contains("login") || lower.contains("ingia")))
        ) {
            return NeliVoiceCommand(
                action = NeliVoiceAction.SIGN_IN_GOOGLE,
                section = NeliAppSection.SIGN_IN,
                source = effectiveSource,
                rawInput = sanitized
            ).validatedOrNull()
        }

        if (lower in setOf(
                "sign up", "signup", "create account", "create an account", "create new account",
                "register", "register account", "open sign up", "jisajili", "fungua akaunti mpya"
            ) || lower.startsWith("sign up ") || lower.startsWith("register ")
        ) {
            return NeliVoiceCommand(
                action = NeliVoiceAction.SIGN_UP,
                section = NeliAppSection.SIGN_IN,
                source = effectiveSource,
                rawInput = sanitized
            ).validatedOrNull()
        }

        if (lower in setOf(
                "sign in", "signin", "log in", "login", "sign me in", "log me in",
                "open sign in", "open login", "open log in", "account login",
                "ingia", "ingia kwenye akaunti", "fungua login"
            ) || lower.startsWith("sign in ") || lower.startsWith("log in ") || lower.startsWith("login ")
        ) {
            return NeliVoiceCommand(
                action = NeliVoiceAction.SIGN_IN,
                section = NeliAppSection.SIGN_IN,
                source = effectiveSource,
                rawInput = sanitized
            ).validatedOrNull()
        }

        if (lower in setOf(
                "sign out", "signout", "log out", "logout", "sign me out", "log me out",
                "toka kwenye akaunti", "ondoka kwenye akaunti"
            )
        ) {
            return NeliVoiceCommand(
                action = NeliVoiceAction.SIGN_OUT,
                source = effectiveSource,
                rawInput = sanitized
            ).validatedOrNull()
        }

        if (lower in setOf(
                "premium", "open premium", "go premium", "subscribe", "upgrade", "upgrade to premium",
                "buy premium", "vip", "open vip", "subscription", "plans", "lipia", "jiunge na premium"
            )
        ) {
            return NeliVoiceCommand(
                action = NeliVoiceAction.OPEN_PREMIUM,
                section = NeliAppSection.PREMIUM,
                source = effectiveSource,
                rawInput = sanitized
            ).validatedOrNull()
        }

        if (lower in setOf("go back", "back", "navigate back", "previous page", "return", "rudi nyuma", "rudi")) {
            return NeliVoiceCommand(
                action = NeliVoiceAction.GO_BACK,
                source = effectiveSource,
                rawInput = sanitized
            ).validatedOrNull()
        }

        // 1. Playback transport controls
        if (lower in setOf("pause", "pause playback", "pause video", "pause movie", "pause neliplay", "pause neli tv", "simamisha", "pumzisha") ||
            lower.startsWith("pause ")
        ) {
            return NeliVoiceCommand(
                action = NeliVoiceAction.PAUSE_PLAYBACK,
                source = effectiveSource,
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
                source = effectiveSource,
                rawInput = sanitized
            ).validatedOrNull()
        }

        if (lower in setOf("stop", "stop playback", "stop video", "stop movie", "stop neliplay", "close player", "exit player", "funga video")) {
            return NeliVoiceCommand(
                action = NeliVoiceAction.STOP_PLAYBACK,
                source = effectiveSource,
                rawInput = sanitized
            ).validatedOrNull()
        }

        if (lower.contains("next episode") || lower in setOf("next", "skip episode", "play next", "play the next episode", "sehemu inayofuata")) {
            return NeliVoiceCommand(
                action = NeliVoiceAction.NEXT_EPISODE,
                source = effectiveSource,
                rawInput = sanitized
            ).validatedOrNull()
        }

        if (lower.contains("previous episode") || lower in setOf("previous", "play previous", "play the previous episode", "last episode", "sehemu iliyopita")) {
            return NeliVoiceCommand(
                action = NeliVoiceAction.PREVIOUS_EPISODE,
                source = effectiveSource,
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
                source = effectiveSource,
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
                source = effectiveSource,
                rawInput = sanitized
            ).validatedOrNull()
        }

        // 1b. Audio, volume & language controls
        if (lower in setOf("mute", "mute audio", "mute sound", "mute volume", "silence", "zima sauti", "nyamazisha")) {
            return NeliVoiceCommand(action = NeliVoiceAction.MUTE_AUDIO, source = effectiveSource, rawInput = sanitized).validatedOrNull()
        }
        if (lower in setOf("unmute", "unmute audio", "unmute sound", "restore sound", "washa sauti", "rudisha sauti")) {
            return NeliVoiceCommand(action = NeliVoiceAction.UNMUTE_AUDIO, source = effectiveSource, rawInput = sanitized).validatedOrNull()
        }
        if (lower in setOf("volume up", "turn up volume", "increase volume", "louder", "ongeza sauti", "pandisha sauti")) {
            return NeliVoiceCommand(action = NeliVoiceAction.VOLUME_UP, source = effectiveSource, rawInput = sanitized).validatedOrNull()
        }
        if (lower in setOf("volume down", "turn down volume", "decrease volume", "quieter", "lower volume", "punguza sauti", "shusha sauti")) {
            return NeliVoiceCommand(action = NeliVoiceAction.VOLUME_DOWN, source = effectiveSource, rawInput = sanitized).validatedOrNull()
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
                source = effectiveSource,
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
                source = effectiveSource,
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
                    source = effectiveSource,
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
                        source = effectiveSource,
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
                    source = effectiveSource,
                    rawInput = sanitized
                ).validatedOrNull()
            }
        }

        if (lower in setOf("clear watch history", "clear history", "reset watch history", "futa historia", "futa historia ya kuangalia")) {
            return NeliVoiceCommand(
                action = NeliVoiceAction.CLEAR_WATCH_HISTORY,
                source = effectiveSource,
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
                    source = effectiveSource,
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
                    source = effectiveSource,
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
                    source = effectiveSource,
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
                    source = effectiveSource,
                    rawInput = sanitized
                ).validatedOrNull()
            }
        }

        // 2. Open app or section commands
        if (lower in setOf("open neliplay", "launch neliplay", "start neliplay", "open neli tv", "fungua neliplay")) {
            return NeliVoiceCommand(
                action = NeliVoiceAction.OPEN_APP,
                section = NeliAppSection.HOME,
                source = effectiveSource,
                rawInput = sanitized
            ).validatedOrNull()
        }

        val openPrefixMatch = Regex("""^(?:open|go to|show|navigate to|switch to|fungua)\s+(?:my\s+|the\s+)?(.+)$""", RegexOption.IGNORE_CASE)
            .find(text)
        if (openPrefixMatch != null) {
            val target = openPrefixMatch.groupValues[1].trim()
            val mappedSection = NeliAppSection.fromSlug(target)
            if (mappedSection != null) {
                return buildSectionCommand(mappedSection, effectiveSource, sanitized)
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
            source = effectiveSource,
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
