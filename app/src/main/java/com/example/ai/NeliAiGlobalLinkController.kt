package com.example.ai

import android.content.Context
import com.example.globallink.GlobalLinkApiClient
import com.example.globallink.GlobalLinkConversation
import com.example.globallink.GlobalLinkConversationMessage
import com.example.globallink.GlobalLinkHealth
import com.example.globallink.GlobalLinkResult
import com.example.globallink.NeliAiPersonalityMode
import com.example.globallink.PlaybackService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.util.UUID

data class NeliAiUiState(
    val personalityMode: NeliAiPersonalityMode = NeliAiPersonalityMode.FRIENDLY,
    val activeConversationId: String? = null,
    val conversations: List<GlobalLinkConversation> = emptyList(),
    val messages: List<GlobalLinkConversationMessage> = emptyList(),
    val isSending: Boolean = false,
    val isConnecting: Boolean = false,
    val isGlobalLinkReachable: Boolean = false,
    val isAuthenticated: Boolean = false,
    val activeProviderLabel: String = "GLOBAL LINK AI DRIVER",
    val discoveredToolCount: Int = 0,
    val connectionError: String? = null,
    val voiceRepliesEnabled: Boolean = true
)

/**
 * Brand-new Neli AI Controller powered 100% by GLOBAL LINK AI DRIVER.
 *
 * - Zero local AI brain, zero independent local AI memory database, zero direct Groq/Gemini keys.
 * - Cleans up obsolete legacy `neli_ai_brain_memory_v1` SharedPreferences without touching any
 *   NeliPlay Room tables (accounts, subscriptions, downloads, watchlists remain 100% preserved).
 * - Sends all messages, voice transcripts, personality modes, and conversation IDs directly to
 *   GLOBAL LINK (`/api/v1/ai/command`, `/api/v1/ai/settings`, `/api/v1/conversations`).
 * - Executes authorized NeliPlay app actions returned by GLOBAL LINK via [PlaybackService] and
 *   reports the real execution result back to GLOBAL LINK for final response generation.
 * - Shows a clear connection error when GLOBAL LINK is unavailable; NEVER silently switches to
 *   any legacy/fake AI implementation.
 */
class NeliAiGlobalLinkController(
    private val context: Context,
    private val apiClient: GlobalLinkApiClient = GlobalLinkApiClient.defaultInstance,
    private val playbackService: PlaybackService
) {
    private val appContext = context.applicationContext
    private val prefs by lazy {
        appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _uiState = MutableStateFlow(
        NeliAiUiState(
            personalityMode = NeliAiPersonalityMode.fromId(
                runCatching { appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).getString(KEY_MODE, null) }.getOrNull()
            ),
            activeConversationId = runCatching {
                appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).getString(KEY_ACTIVE_CONV, null)
            }.getOrNull()
        )
    )
    val uiState: StateFlow<NeliAiUiState> = _uiState.asStateFlow()

    init {
        purgeObsoleteLegacyAiMemoryOnce()
    }

    /**
     * Safely removes ONLY the obsolete legacy AI SharedPreferences store (`neli_ai_brain_memory_v1`).
     * Never touches NeliDatabase (Room), Firebase auth/subscriptions, downloads, or watch history.
     */
    private fun purgeObsoleteLegacyAiMemoryOnce() {
        runCatching {
            if (!prefs.getBoolean(KEY_LEGACY_PURGED, false)) {
                appContext.getSharedPreferences("neli_ai_brain_memory_v1", Context.MODE_PRIVATE)
                    .edit()
                    .clear()
                    .apply()
                prefs.edit().putBoolean(KEY_LEGACY_PURGED, true).apply()
            }
        }
    }

    fun initializeSession() {
        scope.launch {
            refreshConnectionAndConversations()
        }
    }

    suspend fun refreshConnectionAndConversations() {
        _uiState.value = _uiState.value.copy(isConnecting = true, connectionError = null)
        val health = apiClient.getHealth()
        if (health is GlobalLinkResult.Failure) {
            _uiState.value = _uiState.value.copy(
                isConnecting = false,
                isGlobalLinkReachable = false,
                isAuthenticated = false,
                connectionError = health.message
            )
            return
        }
        val hData: GlobalLinkHealth = (health as GlobalLinkResult.Success).data
        val providerSummary = hData.configuredAiProviders.joinToString(", ").ifBlank { "GLOBAL LINK" }

        if (!apiClient.hasValidClientToken()) {
            _uiState.value = _uiState.value.copy(
                isConnecting = false,
                isGlobalLinkReachable = hData.ok,
                isAuthenticated = false,
                activeProviderLabel = "GLOBAL LINK ($providerSummary)",
                connectionError = "GLOBAL LINK is online, but GLOBAL_LINK_CLIENT_TOKEN is not configured in Secrets / .env."
            )
            return
        }

        val me = apiClient.getAuthMe()
        if (me is GlobalLinkResult.Failure) {
            _uiState.value = _uiState.value.copy(
                isConnecting = false,
                isGlobalLinkReachable = hData.ok,
                isAuthenticated = false,
                activeProviderLabel = "GLOBAL LINK ($providerSummary)",
                connectionError = me.message
            )
            return
        }

        val caps = apiClient.discoverCapabilities()
        val toolCount = (caps as? GlobalLinkResult.Success)?.data?.tools?.size ?: 0
        val convRes = apiClient.listConversations()
        val conversations = (convRes as? GlobalLinkResult.Success)?.data.orEmpty()

        val activeId = _uiState.value.activeConversationId
            ?.takeIf { id -> conversations.any { it.id == id } }
            ?: conversations.firstOrNull()?.id

        val loadedMessages = if (!activeId.isNullOrBlank()) {
            (apiClient.getConversationMessages(activeId) as? GlobalLinkResult.Success)?.data.orEmpty()
        } else {
            _uiState.value.messages
        }

        _uiState.value = _uiState.value.copy(
            isConnecting = false,
            isGlobalLinkReachable = hData.ok,
            isAuthenticated = true,
            activeProviderLabel = "GLOBAL LINK • $providerSummary",
            discoveredToolCount = toolCount,
            conversations = conversations,
            activeConversationId = activeId,
            messages = loadedMessages,
            connectionError = null
        )
    }

    fun selectPersonalityMode(mode: NeliAiPersonalityMode) {
        prefs.edit().putString(KEY_MODE, mode.id).apply()
        _uiState.value = _uiState.value.copy(personalityMode = mode)
        if (apiClient.hasValidClientToken()) {
            scope.launch {
                apiClient.updateAiSettings(
                    personalityMode = mode,
                    assistantName = "Neli AI",
                    preferredProvider = "auto"
                )
            }
        }
    }

    fun toggleVoiceReplies() {
        _uiState.value = _uiState.value.copy(voiceRepliesEnabled = !_uiState.value.voiceRepliesEnabled)
    }

    fun startNewConversation(title: String = "NeliPlay Chat") {
        scope.launch {
            _uiState.value = _uiState.value.copy(isConnecting = true, connectionError = null)
            when (val res = apiClient.createConversation(title)) {
                is GlobalLinkResult.Success -> {
                    val created = res.data
                    prefs.edit().putString(KEY_ACTIVE_CONV, created.id).apply()
                    _uiState.value = _uiState.value.copy(
                        isConnecting = false,
                        activeConversationId = created.id,
                        conversations = listOf(created) + _uiState.value.conversations.filterNot { it.id == created.id },
                        messages = emptyList(),
                        connectionError = null
                    )
                }
                is GlobalLinkResult.Failure -> {
                    _uiState.value = _uiState.value.copy(
                        isConnecting = false,
                        connectionError = res.message
                    )
                }
            }
        }
    }

    fun selectConversation(conversationId: String) {
        prefs.edit().putString(KEY_ACTIVE_CONV, conversationId).apply()
        _uiState.value = _uiState.value.copy(activeConversationId = conversationId, isConnecting = true, connectionError = null)
        scope.launch {
            when (val res = apiClient.getConversationMessages(conversationId)) {
                is GlobalLinkResult.Success -> {
                    _uiState.value = _uiState.value.copy(
                        isConnecting = false,
                        messages = res.data,
                        connectionError = null
                    )
                }
                is GlobalLinkResult.Failure -> {
                    _uiState.value = _uiState.value.copy(
                        isConnecting = false,
                        connectionError = res.message
                    )
                }
            }
        }
    }

    /**
     * Sends a user message or voice transcript to GLOBAL LINK AI DRIVER.
     * If GLOBAL LINK returns an authorized NeliPlay tool instruction or remote command:
     * 1. Executes the REAL operation via [PlaybackService].
     * 2. Reports the REAL execution result back to GLOBAL LINK.
     * 3. Displays GLOBAL LINK's final response.
     */
    suspend fun sendMessage(
        rawText: String,
        onAssistantReply: (String) -> Unit = {}
    ): GlobalLinkResult<String> {
        val text = rawText.trim()
        if (text.isBlank()) return GlobalLinkResult.Failure("Message cannot be empty.")

        val currentMode = _uiState.value.personalityMode
        val userMsg = GlobalLinkConversationMessage(
            id = "u_${UUID.randomUUID()}",
            role = "user",
            content = text,
            personalityMode = currentMode
        )
        _uiState.value = _uiState.value.copy(
            messages = _uiState.value.messages + userMsg,
            isSending = true,
            connectionError = null
        )

        val appContextSummary = buildCompactAppContextSummary()
        val res = apiClient.sendAiCommand(
            command = text,
            conversationId = _uiState.value.activeConversationId,
            personalityMode = currentMode,
            preferredProvider = "auto",
            executeReadOnly = true,
            appContextSummary = appContextSummary
        )

        return when (res) {
            is GlobalLinkResult.Failure -> {
                _uiState.value = _uiState.value.copy(
                    isSending = false,
                    connectionError = res.message
                )
                res
            }
            is GlobalLinkResult.Success -> {
                val aiResp = res.data
                var finalConversationId = aiResp.conversationId.ifBlank { _uiState.value.activeConversationId.orEmpty() }
                if (finalConversationId.isNotBlank()) {
                    prefs.edit().putString(KEY_ACTIVE_CONV, finalConversationId).apply()
                }

                var finalReply = aiResp.replyText
                var finalProvider = aiResp.providerUsed

                // Execute authorized tool instruction or remote command returned by GLOBAL LINK
                val toolToRun = aiResp.pendingToolCall
                val remoteCmd = aiResp.remoteCommand
                if (toolToRun != null || remoteCmd != null) {
                    val cmdName = remoteCmd?.command ?: toolToRun!!.toolName
                    val paramsJson = remoteCmd?.params ?: runCatching { JSONObject(toolToRun!!.rawParamsJson) }.getOrDefault(JSONObject())
                    val execResult = withContext(Dispatchers.Main.immediate) {
                        playbackService.executeAuthorizedCommand(cmdName, paramsJson)
                    }

                    // If command has a server command ID, report real execution outcome directly
                    val cmdId = remoteCmd?.commandId?.ifBlank { toolToRun?.commandId.orEmpty() }.orEmpty()
                    if (cmdId.isNotBlank()) {
                        apiClient.ackCommand(cmdId, "Executed by NeliPlay AI client")
                        apiClient.reportCommandResult(
                            commandId = cmdId,
                            ok = execResult.ok,
                            result = execResult.data,
                            error = execResult.error
                        )
                    }

                    // Return the REAL execution result to GLOBAL LINK so GLOBAL LINK generates the final reply
                    val followUpPrompt = "Tool execution result for '$cmdName': ok=${execResult.ok}, summary=${execResult.summary}, data=${execResult.data}, error=${execResult.error ?: "none"}. Provide a natural final reply to the user based strictly on this real result."
                    val followUp = apiClient.sendAiCommand(
                        command = followUpPrompt,
                        conversationId = finalConversationId.ifBlank { null },
                        personalityMode = currentMode,
                        preferredProvider = "auto",
                        executeReadOnly = false
                    )
                    if (followUp is GlobalLinkResult.Success && followUp.data.replyText.isNotBlank()) {
                        finalReply = followUp.data.replyText
                        finalProvider = followUp.data.providerUsed.ifBlank { finalProvider }
                        if (followUp.data.conversationId.isNotBlank()) {
                            finalConversationId = followUp.data.conversationId
                        }
                    } else if (finalReply.isBlank()) {
                        finalReply = execResult.summary
                    }
                }

                val safeReply = finalReply.ifBlank { "GLOBAL LINK completed the request with an empty response." }
                val assistantMsg = GlobalLinkConversationMessage(
                    id = "a_${UUID.randomUUID()}",
                    role = "assistant",
                    content = safeReply,
                    provider = finalProvider,
                    personalityMode = currentMode
                )
                _uiState.value = _uiState.value.copy(
                    activeConversationId = finalConversationId.ifBlank { _uiState.value.activeConversationId },
                    messages = _uiState.value.messages + assistantMsg,
                    isSending = false,
                    isAuthenticated = true,
                    isGlobalLinkReachable = true,
                    connectionError = null
                )
                onAssistantReply(safeReply)
                GlobalLinkResult.Success(safeReply)
            }
        }
    }

    private fun buildCompactAppContextSummary(): String {
        val host = playbackService.actionHost ?: return "NeliPlay active"
        val ch = host.getActiveChannel()
        val liveCount = host.getLiveChannels().size
        val catalogCount = host.getMediaCatalog().size
        return buildString {
            append("catalog=").append(catalogCount)
            append(", live_channels=").append(liveCount)
            if (ch != null) {
                append(", now_playing=").append(ch.name.take(40))
                append(", is_live=").append(ch.isLiveBroadcast)
            }
        }
    }

    companion object {
        private const val PREFS_NAME = "neli_ai_global_link_ui_v1"
        private const val KEY_MODE = "selected_personality_mode"
        private const val KEY_ACTIVE_CONV = "active_conversation_id"
        private const val KEY_LEGACY_PURGED = "legacy_ai_memory_purged"
    }
}
