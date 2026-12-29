package com.example.globallink

import org.json.JSONObject

/**
 * Verified production URLs & OpenAPI 3.1.0 endpoint paths for GLOBAL LINK AI DRIVER.
 * Every route below was verified against live `GET /api/v1/openapi.json` and `GET /api/v1/docs`.
 */
object GlobalLinkEndpoints {
    const val PRODUCTION_BASE_URL = "https://global-link-ai-driver.ai.studio"
    const val CLOUD_RUN_BASE_URL = "https://global-link-ai-driver-249233555383.europe-west2.run.app"
    const val PREVIEW_BASE_URL = "https://ais-pre-weju4cst2lmvdftm2tubct-625941770891.europe-west2.run.app"

    // System & Documentation
    const val HEALTH = "/api/v1/health"
    const val OPENAPI = "/api/v1/openapi.json"
    const val DOCS = "/api/v1/docs"

    // Auth & Permissions
    const val AUTH_ME = "/api/v1/auth/me"
    const val AUTH_TOKEN_ROTATE = "/api/v1/auth/token/rotate"
    const val AUTH_TOKEN_REVOKE = "/api/v1/auth/token/revoke"
    const val PERMISSIONS = "/api/v1/permissions"

    // AI Brain & Shared Memory
    const val AI_PROVIDERS = "/api/v1/ai/providers"
    const val AI_SETTINGS = "/api/v1/ai/settings"
    const val AI_COMMAND = "/api/v1/ai/command"
    const val CONVERSATIONS = "/api/v1/conversations"
    const val MEMORY = "/api/v1/memory"
    const val MEMORY_SEARCH = "/api/v1/memory/search"
    const val PREFERENCES = "/api/v1/preferences"

    // Dynamic Integrations, Tool Registry & MCP Gateway
    const val DISCOVERY = "/api/v1/discovery"
    const val INTEGRATIONS = "/api/v1/integrations"
    const val TOOLS = "/api/v1/tools"
    const val TOOLS_REGISTRY = "/api/v1/tools/registry"
    const val TOOLS_EXECUTE = "/api/v1/tools/execute"
    const val MCP_SERVERS = "/api/v1/mcp/servers"
    const val MCP_TOOLS = "/api/v1/mcp/tools"
    const val MCP_TOOLS_EXECUTE = "/api/v1/mcp/tools/execute"

    // GLP Devices & NeliPlay Remote Control
    const val DEVICES = "/api/v1/devices"
    const val DEVICES_REGISTER = "/api/v1/devices/register"
    const val DEVICES_PAIR_ISSUE = "/api/v1/devices/pair/issue"
    const val DEVICES_PAIR_CONFIRM = "/api/v1/devices/pair/confirm"
    const val DEVICES_HEARTBEAT = "/api/v1/devices/heartbeat"
    const val GLP_SPEC = "/api/v1/glp/spec"
    const val GLP_MESSAGES = "/api/v1/glp/messages"
    const val NELIPLAY_COMMANDS = "/api/v1/neliplay/commands"
    const val COMMANDS = "/api/v1/commands"
    const val EVENTS_SUBSCRIPTIONS = "/api/v1/events/subscriptions"
    const val WS_PATH = "/ws"
}

/**
 * Three selectable Neli AI personality modes sent directly to GLOBAL LINK AI DRIVER
 * (`PUT /api/v1/ai/settings` + context envelope on `POST /api/v1/ai/command`).
 */
enum class NeliAiPersonalityMode(
    val id: String,
    val displayTitle: String,
    val shortBadge: String,
    val responseMode: String,
    val personalityInstruction: String
) {
    FRIENDLY(
        id = "friendly",
        displayTitle = "Friendly Mode",
        shortBadge = "Friendly",
        responseMode = "balanced",
        personalityInstruction = "Warm, charming, humorous, and natural conversational companion for NeliPlay. Can share witty jokes and friendly movie/TV chat."
    ),
    BUSINESS_FOCUS(
        id = "business_focus",
        displayTitle = "Business & Focus Mode",
        shortBadge = "Business",
        responseMode = "concise",
        personalityInstruction = "Professional, serious, concise, and disciplined assistant focused on business, coding, technical work, and high-signal decisions."
    ),
    STUDY_NOTEBOOK(
        id = "study_notebook",
        displayTitle = "Study & Notebook Mode",
        shortBadge = "Study",
        responseMode = "detailed",
        personalityInstruction = "Patient teacher who explains concepts clearly step-by-step, organizes structured study notes, and summarizes complex information."
    );

    companion object {
        fun fromId(raw: String?): NeliAiPersonalityMode =
            entries.firstOrNull { it.id.equals(raw?.trim(), ignoreCase = true) } ?: FRIENDLY
    }
}

sealed class GlobalLinkResult<out T> {
    data class Success<T>(val data: T, val httpCode: Int = 200) : GlobalLinkResult<T>()
    data class Failure(
        val message: String,
        val httpCode: Int? = null,
        val isAuthError: Boolean = false,
        val isNetworkError: Boolean = false,
        val isNotConfigured: Boolean = false
    ) : GlobalLinkResult<Nothing>()
}

data class GlobalLinkHealth(
    val ok: Boolean,
    val service: String,
    val apiVersion: String,
    val protocol: String,
    val connectedDevices: Int,
    val configuredAiProviders: List<String>,
    val timestamp: String
)

data class GlobalLinkAuthProfile(
    val appId: String,
    val appName: String,
    val tokenId: String,
    val scopes: List<String>,
    val authorizedIntegrations: List<String>
)

data class GlobalLinkIntegrationInfo(
    val id: String,
    val name: String,
    val status: String,
    val actions: List<String>
)

data class GlobalLinkToolDescriptor(
    val kind: String, // "integration_action" | "mcp_tool"
    val integrationId: String,
    val actionId: String,
    val toolName: String,
    val description: String
)

data class GlobalLinkCapabilityRegistry(
    val integrations: List<GlobalLinkIntegrationInfo>,
    val tools: List<GlobalLinkToolDescriptor>,
    val neliPlayCommands: List<String>,
    val discoveredAtMs: Long = System.currentTimeMillis()
) {
    fun findIntegrationAction(
        integrationCandidates: List<String>,
        actionCandidates: List<String>
    ): GlobalLinkToolDescriptor? {
        for (tool in tools) {
            val idMatch = integrationCandidates.any { cand ->
                tool.integrationId.equals(cand, ignoreCase = true) ||
                    tool.integrationId.contains(cand, ignoreCase = true)
            }
            if (!idMatch) continue
            val actMatch = actionCandidates.any { act ->
                tool.actionId.equals(act, ignoreCase = true) ||
                    tool.toolName.equals(act, ignoreCase = true) ||
                    tool.actionId.contains(act, ignoreCase = true) ||
                    tool.toolName.contains(act, ignoreCase = true)
            }
            if (actMatch) return tool
        }
        return null
    }
}

data class GlobalLinkAiCommandResponse(
    val replyText: String,
    val conversationId: String,
    val providerUsed: String,
    val pendingToolCall: GlobalLinkToolInstruction? = null,
    val remoteCommand: GlobalLinkRemoteCommand? = null,
    val rawJson: String = ""
)

data class GlobalLinkToolInstruction(
    val toolName: String,
    val commandId: String = "",
    val params: Map<String, String> = emptyMap(),
    val rawParamsJson: String = "{}"
)

data class GlobalLinkConversation(
    val id: String,
    val title: String,
    val updatedAt: String = "",
    val messageCount: Int = 0
)

data class GlobalLinkConversationMessage(
    val id: String,
    val role: String, // "user" | "assistant" | "tool"
    val content: String,
    val timestamp: String = "",
    val provider: String = "",
    val personalityMode: NeliAiPersonalityMode? = null
)

data class GlobalLinkMemoryItem(
    val id: String,
    val category: String,
    val key: String,
    val value: String
)

data class GlobalLinkDevice(
    val id: String,
    val name: String,
    val deviceType: String,
    val paired: Boolean,
    val online: Boolean,
    val pairingCode: String = "",
    val capabilities: List<String> = emptyList()
)

data class GlobalLinkPairingTicket(
    val deviceId: String,
    val pairingCode: String,
    val pairUri: String,
    val qrPngDataUrl: String,
    val expiresAt: String = ""
)

data class GlobalLinkRemoteCommand(
    val commandId: String,
    val targetDeviceId: String,
    val sourceDeviceId: String = "",
    val command: String,
    val params: JSONObject = JSONObject(),
    val status: String = "pending"
)

enum class ProviderRouteStatus {
    GLOBAL_LINK_PRIMARY,
    ORIGINAL_PROVIDER_FALLBACK
}

data class GlobalLinkServiceOwnershipEntry(
    val domain: String,
    val currentOwner: String,
    val globalLinkRole: String,
    val migrationStatus: String,
    val notes: String
)
