package com.example.globallink

import android.util.Log
import com.example.BuildConfig
import com.example.data.executeCancellable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.ConnectionPool
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

/**
 * Production REST API client for GLOBAL LINK AI DRIVER (`https://global-link-ai-driver.ai.studio`).
 *
 * Security & Architecture Rules:
 * - Reads `BuildConfig.GLOBAL_LINK_BASE_URL` and `BuildConfig.GLOBAL_LINK_CLIENT_TOKEN` from
 *   Secrets Gradle Plugin (`.env` / AI Studio Secrets panel) — NEVER hardcodes tokens in source code.
 * - Never exposes tokens in UI messages, exception strings, or Android logs.
 * - Only calls routes verified against live `GET /api/v1/openapi.json`.
 * - Never invents fake responses when GLOBAL LINK is unreachable or unconfigured.
 */
class GlobalLinkApiClient(
    private val baseUrlProvider: () -> String = { resolveConfiguredBaseUrl() },
    private val tokenProvider: () -> String = { resolveConfiguredClientToken() },
    private val httpClient: OkHttpClient = sharedHttpClient
) {

    @Volatile
    var cachedCapabilities: GlobalLinkCapabilityRegistry? = null
        private set

    fun resolveBaseUrl(): String {
        val raw = baseUrlProvider().trim().trim('"', '\'').trimEnd('/')
        if (raw.startsWith("https://", ignoreCase = true) ||
            raw.startsWith("http://localhost", ignoreCase = true) ||
            raw.startsWith("http://127.0.0.1", ignoreCase = true)
        ) {
            return raw
        }
        return GlobalLinkEndpoints.PRODUCTION_BASE_URL
    }

    fun hasValidClientToken(): Boolean = normalizeToken(tokenProvider()).isNotBlank()

    internal fun currentBearerTokenOrEmpty(): String = normalizeToken(tokenProvider())

    fun buildWebSocketUrl(deviceId: String): String {
        val base = resolveBaseUrl()
        val wsBase = when {
            base.startsWith("https://", ignoreCase = true) -> "wss://" + base.removePrefix("https://")
            base.startsWith("http://", ignoreCase = true) -> "ws://" + base.removePrefix("http://")
            else -> "wss://global-link-ai-driver.ai.studio"
        }
        val encodedDevice = URLEncoder.encode(deviceId.trim(), "UTF-8")
        // Permanent client tokens are NEVER placed in WebSocket URL query strings;
        // auth is sent via the `Authorization: Bearer <token>` HTTP upgrade header.
        return "$wsBase${GlobalLinkEndpoints.WS_PATH}?device_id=$encodedDevice"
    }

    // ── System & Health ───────────────────────────────────────────────────────────────

    suspend fun getHealth(): GlobalLinkResult<GlobalLinkHealth> =
        executeJsonRequest("GET", GlobalLinkEndpoints.HEALTH, requiresAuth = false) { obj ->
            val providersArr = obj.optJSONArray("configured_ai_providers")
            val providers = buildList {
                if (providersArr != null) {
                    for (i in 0 until providersArr.length()) {
                        val p = providersArr.optString(i, "").trim()
                        if (p.isNotBlank()) add(p)
                    }
                }
            }
            GlobalLinkHealth(
                ok = obj.optBoolean("ok", false),
                service = obj.optString("service", "global-link-ai-driver"),
                apiVersion = obj.optString("api_version", "v1"),
                protocol = obj.optString("protocol", "glp/1.0"),
                connectedDevices = obj.optInt("connected_devices", 0),
                configuredAiProviders = providers,
                timestamp = obj.optString("timestamp", "")
            )
        }

    // ── Auth & Permissions ────────────────────────────────────────────────────────────

    suspend fun getAuthMe(): GlobalLinkResult<GlobalLinkAuthProfile> =
        executeJsonRequest("GET", GlobalLinkEndpoints.AUTH_ME, requiresAuth = true) { obj ->
            val app = obj.optJSONObject("app") ?: obj.optJSONObject("application") ?: obj
            GlobalLinkAuthProfile(
                appId = app.optString("id", obj.optString("app_id", "")),
                appName = app.optString("name", obj.optString("app_name", "NeliPlay")),
                tokenId = obj.optJSONObject("token")?.optString("id", "")
                    ?: obj.optString("token_id", ""),
                scopes = jsonArrayToStrings(obj.optJSONArray("scopes") ?: obj.optJSONArray("effective_scopes")),
                authorizedIntegrations = jsonArrayToStrings(obj.optJSONArray("authorized_integrations"))
            )
        }

    suspend fun getPermissions(): GlobalLinkResult<JSONObject> =
        executeJsonRequest("GET", GlobalLinkEndpoints.PERMISSIONS, requiresAuth = true) { it }

    // ── Dynamic Capability & Tool Discovery ───────────────────────────────────────────

    suspend fun discoverCapabilities(
        targetDeviceId: String? = null,
        forceRefresh: Boolean = false
    ): GlobalLinkResult<GlobalLinkCapabilityRegistry> {
        val cached = cachedCapabilities
        if (!forceRefresh && cached != null && (System.currentTimeMillis() - cached.discoveredAtMs) < 120_000L) {
            return GlobalLinkResult.Success(cached)
        }
        val query = if (!targetDeviceId.isNullOrBlank()) {
            "?target_device_id=${URLEncoder.encode(targetDeviceId.trim(), "UTF-8")}"
        } else {
            ""
        }
        val result = executeJsonRequest(
            "GET",
            "${GlobalLinkEndpoints.DISCOVERY}$query",
            requiresAuth = true
        ) { obj ->
            parseCapabilityRegistry(obj)
        }
        if (result is GlobalLinkResult.Success) {
            cachedCapabilities = result.data
        }
        return result
    }

    suspend fun getToolRegistry(): GlobalLinkResult<List<GlobalLinkToolDescriptor>> =
        executeJsonRequest("GET", GlobalLinkEndpoints.TOOLS_REGISTRY, requiresAuth = true) { obj ->
            parseToolDescriptors(obj.optJSONArray("tools") ?: obj.optJSONArray("registry"))
        }

    suspend fun checkIntegrationHealth(
        integrationId: String,
        live: Boolean = false
    ): GlobalLinkResult<JSONObject> {
        val safeId = URLEncoder.encode(integrationId.trim(), "UTF-8")
        return executeJsonRequest(
            "GET",
            "${GlobalLinkEndpoints.INTEGRATIONS}/$safeId/health?live=$live",
            requiresAuth = true
        ) { it }
    }

    suspend fun executeTool(
        kind: String,
        integrationId: String? = null,
        actionId: String? = null,
        toolName: String? = null,
        params: JSONObject = JSONObject(),
        approved: Boolean = false
    ): GlobalLinkResult<JSONObject> {
        val body = JSONObject().apply {
            put("kind", kind)
            if (!integrationId.isNullOrBlank()) put("integration_id", integrationId)
            if (!actionId.isNullOrBlank()) put("action_id", actionId)
            if (!toolName.isNullOrBlank()) put("tool_name", toolName)
            put("params", params)
            put("approved", approved)
        }
        return executeJsonRequest(
            "POST",
            GlobalLinkEndpoints.TOOLS_EXECUTE,
            body = body,
            requiresAuth = true
        ) { it }
    }

    // ── AI Brain & Shared Memory ──────────────────────────────────────────────────────

    suspend fun getAiProviders(): GlobalLinkResult<JSONObject> =
        executeJsonRequest("GET", GlobalLinkEndpoints.AI_PROVIDERS, requiresAuth = true) { it }

    suspend fun updateAiSettings(
        personalityMode: NeliAiPersonalityMode,
        assistantName: String = "Neli AI",
        preferredProvider: String = "auto"
    ): GlobalLinkResult<JSONObject> {
        val body = JSONObject().apply {
            put("assistant_name", assistantName)
            put("personality", personalityMode.personalityInstruction)
            put("response_mode", personalityMode.responseMode)
            put("preferred_provider", preferredProvider)
        }
        return executeJsonRequest(
            "PUT",
            GlobalLinkEndpoints.AI_SETTINGS,
            body = body,
            requiresAuth = true
        ) { it }
    }

    suspend fun sendAiCommand(
        command: String,
        conversationId: String? = null,
        personalityMode: NeliAiPersonalityMode = NeliAiPersonalityMode.FRIENDLY,
        preferredProvider: String = "auto",
        executeReadOnly: Boolean = true,
        appContextSummary: String = ""
    ): GlobalLinkResult<GlobalLinkAiCommandResponse> {
        val cleanCmd = command.trim()
        if (cleanCmd.isBlank()) {
            return GlobalLinkResult.Failure("Message cannot be empty.")
        }
        // Attach personality mode + concise NeliPlay context cleanly inside the verified 2000-char command envelope
        val enrichedCommand = buildString {
            append("[NeliPlay Mode: ${personalityMode.displayTitle} | response_mode=${personalityMode.responseMode}]")
            if (appContextSummary.isNotBlank()) {
                append(" [App Context: ")
                append(appContextSummary.take(360))
                append("]")
            }
            append("\n")
            append(cleanCmd)
        }.take(2000)

        val body = JSONObject().apply {
            put("command", enrichedCommand)
            if (!conversationId.isNullOrBlank()) put("conversation_id", conversationId.trim())
            put("preferred_provider", preferredProvider)
            put("execute_read_only", executeReadOnly)
        }
        return executeJsonRequest(
            "POST",
            GlobalLinkEndpoints.AI_COMMAND,
            body = body,
            requiresAuth = true
        ) { obj ->
            val reply = obj.optString("reply", "")
                .ifBlank { obj.optString("response", "") }
                .ifBlank { obj.optString("message", "") }
                .ifBlank { obj.optString("text", "") }
                .ifBlank { obj.optJSONObject("output")?.optString("text", "").orEmpty() }
                .trim()
            val convId = obj.optString("conversation_id", conversationId.orEmpty()).trim()
            val provider = obj.optString("provider", obj.optString("provider_used", "global_link")).trim()

            // Parse optional tool instruction or remote command returned by GLOBAL LINK
            val toolObj = obj.optJSONObject("tool_call")
                ?: obj.optJSONObject("tool_instruction")
                ?: obj.optJSONArray("tool_calls")?.optJSONObject(0)
            val toolInstruction = toolObj?.let { t ->
                val name = t.optString("tool_name", t.optString("name", t.optString("action", ""))).trim()
                val pObj = t.optJSONObject("params") ?: t.optJSONObject("arguments") ?: JSONObject()
                if (name.isNotBlank()) {
                    GlobalLinkToolInstruction(
                        toolName = name,
                        commandId = t.optString("command_id", t.optString("id", "")),
                        params = jsonObjectToStringMap(pObj),
                        rawParamsJson = pObj.toString()
                    )
                } else null
            }

            val cmdObj = obj.optJSONObject("remote_command") ?: obj.optJSONObject("neliplay_command")
            val remoteCommand = cmdObj?.let { parseRemoteCommand(it) }

            GlobalLinkAiCommandResponse(
                replyText = reply,
                conversationId = convId,
                providerUsed = provider,
                pendingToolCall = toolInstruction,
                remoteCommand = remoteCommand,
                rawJson = obj.toString()
            )
        }
    }

    suspend fun listConversations(): GlobalLinkResult<List<GlobalLinkConversation>> =
        executeJsonRequest("GET", GlobalLinkEndpoints.CONVERSATIONS, requiresAuth = true) { obj ->
            val arr = obj.optJSONArray("conversations") ?: obj.optJSONArray("items") ?: JSONArray()
            buildList {
                for (i in 0 until arr.length()) {
                    val item = arr.optJSONObject(i) ?: continue
                    val id = item.optString("id", "").trim()
                    if (id.isNotBlank()) {
                        add(
                            GlobalLinkConversation(
                                id = id,
                                title = item.optString("title", "Shared Chat").ifBlank { "Shared Chat" },
                                updatedAt = item.optString("updated_at", item.optString("created_at", "")),
                                messageCount = item.optInt("message_count", 0)
                            )
                        )
                    }
                }
            }
        }

    suspend fun createConversation(title: String = "NeliPlay AI"): GlobalLinkResult<GlobalLinkConversation> {
        val body = JSONObject().apply { put("title", title.trim().ifBlank { "NeliPlay AI" }) }
        return executeJsonRequest("POST", GlobalLinkEndpoints.CONVERSATIONS, body = body, requiresAuth = true) { obj ->
            val c = obj.optJSONObject("conversation") ?: obj
            GlobalLinkConversation(
                id = c.optString("id", ""),
                title = c.optString("title", title),
                updatedAt = c.optString("created_at", ""),
                messageCount = 0
            )
        }
    }

    suspend fun getConversationMessages(conversationId: String): GlobalLinkResult<List<GlobalLinkConversationMessage>> {
        val safeId = URLEncoder.encode(conversationId.trim(), "UTF-8")
        return executeJsonRequest("GET", "${GlobalLinkEndpoints.CONVERSATIONS}/$safeId", requiresAuth = true) { obj ->
            val arr = obj.optJSONArray("messages")
                ?: obj.optJSONObject("conversation")?.optJSONArray("messages")
                ?: JSONArray()
            buildList {
                for (i in 0 until arr.length()) {
                    val m = arr.optJSONObject(i) ?: continue
                    add(
                        GlobalLinkConversationMessage(
                            id = m.optString("id", "msg_$i"),
                            role = m.optString("role", "assistant"),
                            content = m.optString("content", m.optString("text", "")),
                            timestamp = m.optString("created_at", m.optString("timestamp", "")),
                            provider = m.optString("provider", "")
                        )
                    )
                }
            }
        }
    }

    suspend fun saveMemory(category: String, key: String, value: String): GlobalLinkResult<JSONObject> {
        val body = JSONObject().apply {
            put("category", category)
            put("key", key)
            put("value", value)
        }
        return executeJsonRequest("POST", GlobalLinkEndpoints.MEMORY, body = body, requiresAuth = true) { it }
    }

    suspend fun searchMemory(query: String, category: String? = null): GlobalLinkResult<List<GlobalLinkMemoryItem>> {
        val q = URLEncoder.encode(query.trim(), "UTF-8")
        val cat = if (!category.isNullOrBlank()) "&category=${URLEncoder.encode(category.trim(), "UTF-8")}" else ""
        return executeJsonRequest("GET", "${GlobalLinkEndpoints.MEMORY_SEARCH}?q=$q$cat", requiresAuth = true) { obj ->
            val arr = obj.optJSONArray("memories") ?: obj.optJSONArray("items") ?: JSONArray()
            buildList {
                for (i in 0 until arr.length()) {
                    val m = arr.optJSONObject(i) ?: continue
                    add(
                        GlobalLinkMemoryItem(
                            id = m.optString("id", ""),
                            category = m.optString("category", ""),
                            key = m.optString("key", ""),
                            value = m.optString("value", "")
                        )
                    )
                }
            }
        }
    }

    // ── GLP Devices & Android TV Remote Control ───────────────────────────────────────

    suspend fun registerDevice(
        name: String,
        deviceType: String, // "android" | "android_tv" | "windows"
        permissions: List<String>,
        capabilities: List<String>
    ): GlobalLinkResult<GlobalLinkDevice> {
        val body = JSONObject().apply {
            put("name", name)
            put("device_type", deviceType)
            put("permissions", JSONArray(permissions))
            put("capabilities", JSONArray(capabilities))
        }
        return executeJsonRequest("POST", GlobalLinkEndpoints.DEVICES_REGISTER, body = body, requiresAuth = true) { obj ->
            val d = obj.optJSONObject("device") ?: obj
            GlobalLinkDevice(
                id = d.optString("id", obj.optString("device_id", "")),
                name = d.optString("name", name),
                deviceType = d.optString("device_type", deviceType),
                paired = d.optBoolean("paired", false),
                online = d.optBoolean("online", false),
                pairingCode = obj.optString("pairing_code", d.optString("pairing_code", "")),
                capabilities = jsonArrayToStrings(d.optJSONArray("capabilities"))
            )
        }
    }

    suspend fun issuePairingQr(deviceId: String): GlobalLinkResult<GlobalLinkPairingTicket> {
        val body = JSONObject().apply { put("device_id", deviceId.trim()) }
        return executeJsonRequest("POST", GlobalLinkEndpoints.DEVICES_PAIR_ISSUE, body = body, requiresAuth = true) { obj ->
            GlobalLinkPairingTicket(
                deviceId = obj.optString("device_id", deviceId),
                pairingCode = obj.optString("pairing_code", obj.optString("code", "")),
                pairUri = obj.optString("pair_uri", obj.optString("uri", obj.optString("glp_uri", ""))),
                qrPngDataUrl = obj.optString("qr_data_url", obj.optString("qr_png_data_url", "")),
                expiresAt = obj.optString("expires_at", "")
            )
        }
    }

    suspend fun confirmPairing(
        pairingCode: String,
        setDefault: Boolean = true
    ): GlobalLinkResult<GlobalLinkDevice> {
        val body = JSONObject().apply {
            put("pairing_code", pairingCode.trim())
            put("set_default", setDefault)
        }
        return executeJsonRequest("POST", GlobalLinkEndpoints.DEVICES_PAIR_CONFIRM, body = body, requiresAuth = true) { obj ->
            val d = obj.optJSONObject("device") ?: obj
            GlobalLinkDevice(
                id = d.optString("id", obj.optString("device_id", "")),
                name = d.optString("name", "Paired Device"),
                deviceType = d.optString("device_type", "android_tv"),
                paired = d.optBoolean("paired", true),
                online = d.optBoolean("online", true),
                capabilities = jsonArrayToStrings(d.optJSONArray("capabilities"))
            )
        }
    }

    suspend fun sendHeartbeat(
        deviceId: String,
        capabilities: List<String>
    ): GlobalLinkResult<JSONObject> {
        val body = JSONObject().apply {
            put("device_id", deviceId.trim())
            put("capabilities", JSONArray(capabilities))
        }
        return executeJsonRequest("POST", GlobalLinkEndpoints.DEVICES_HEARTBEAT, body = body, requiresAuth = true) { it }
    }

    suspend fun unpairDevice(deviceId: String): GlobalLinkResult<JSONObject> {
        val safeId = URLEncoder.encode(deviceId.trim(), "UTF-8")
        return executeJsonRequest(
            "POST",
            "${GlobalLinkEndpoints.DEVICES}/$safeId/unpair",
            body = JSONObject(),
            requiresAuth = true
        ) { it }
    }

    suspend fun getNeliPlayCommandsCatalog(): GlobalLinkResult<List<String>> =
        executeJsonRequest("GET", GlobalLinkEndpoints.NELIPLAY_COMMANDS, requiresAuth = true) { obj ->
            val arr = obj.optJSONArray("commands") ?: JSONArray()
            buildList {
                for (i in 0 until arr.length()) {
                    val elem = arr.opt(i)
                    when (elem) {
                        is String -> if (elem.isNotBlank()) add(elem)
                        is JSONObject -> {
                            val name = elem.optString("command", elem.optString("name", elem.optString("id", ""))).trim()
                            if (name.isNotBlank()) add(name)
                        }
                    }
                }
            }
        }

    suspend fun listDeviceCommands(deviceId: String): GlobalLinkResult<List<GlobalLinkRemoteCommand>> {
        val safeId = URLEncoder.encode(deviceId.trim(), "UTF-8")
        return executeJsonRequest("GET", "${GlobalLinkEndpoints.DEVICES}/$safeId/commands", requiresAuth = true) { obj ->
            val arr = obj.optJSONArray("commands") ?: obj.optJSONArray("items") ?: JSONArray()
            buildList {
                for (i in 0 until arr.length()) {
                    val c = arr.optJSONObject(i) ?: continue
                    parseRemoteCommand(c)?.let { add(it) }
                }
            }
        }
    }

    suspend fun ackCommand(commandId: String, note: String): GlobalLinkResult<JSONObject> {
        val safeId = URLEncoder.encode(commandId.trim(), "UTF-8")
        val body = JSONObject().apply { put("note", note) }
        return executeJsonRequest(
            "POST",
            "${GlobalLinkEndpoints.COMMANDS}/$safeId/ack",
            body = body,
            requiresAuth = true
        ) { it }
    }

    suspend fun reportCommandResult(
        commandId: String,
        ok: Boolean,
        result: JSONObject? = null,
        error: String? = null
    ): GlobalLinkResult<JSONObject> {
        val safeId = URLEncoder.encode(commandId.trim(), "UTF-8")
        val body = JSONObject().apply {
            put("ok", ok)
            if (result != null) put("result", result)
            put("error", error ?: JSONObject.NULL)
        }
        return executeJsonRequest(
            "POST",
            "${GlobalLinkEndpoints.COMMANDS}/$safeId/result",
            body = body,
            requiresAuth = true
        ) { it }
    }

    // ── Core HTTP Engine ──────────────────────────────────────────────────────────────

    private suspend fun <T> executeJsonRequest(
        method: String,
        pathAndQuery: String,
        body: JSONObject? = null,
        requiresAuth: Boolean,
        parser: (JSONObject) -> T
    ): GlobalLinkResult<T> = withContext(Dispatchers.IO) {
        val token = currentBearerTokenOrEmpty()
        if (requiresAuth && token.isBlank()) {
            return@withContext GlobalLinkResult.Failure(
                message = "GLOBAL LINK client token is not configured. Add GLOBAL_LINK_CLIENT_TOKEN in AI Studio Secrets or local .env.",
                isAuthError = true,
                isNotConfigured = true
            )
        }

        val fullUrl = "${resolveBaseUrl()}$pathAndQuery"
        if (fullUrl.toHttpUrlOrNull() == null) {
            return@withContext GlobalLinkResult.Failure("Invalid GLOBAL LINK base URL configuration.")
        }

        try {
            val reqBuilder = Request.Builder()
                .url(fullUrl)
                .header("Accept", "application/json")
                .header("User-Agent", "NeliPlay-Android/${BuildConfig.VERSION_NAME}")

            if (requiresAuth && token.isNotBlank()) {
                reqBuilder.header("Authorization", "Bearer $token")
            }

            when (method.uppercase()) {
                "GET" -> reqBuilder.get()
                "DELETE" -> reqBuilder.delete()
                "POST" -> reqBuilder.post((body?.toString() ?: "{}").toRequestBody(JSON_MEDIA_TYPE))
                "PUT" -> reqBuilder.put((body?.toString() ?: "{}").toRequestBody(JSON_MEDIA_TYPE))
                else -> reqBuilder.method(method.uppercase(), body?.toString()?.toRequestBody(JSON_MEDIA_TYPE))
            }

            httpClient.executeCancellable(reqBuilder.build()).use { resp ->
                val rawBody = resp.body?.string().orEmpty().trim()
                val parsedObj = if (rawBody.startsWith("{")) {
                    runCatching { JSONObject(rawBody) }.getOrNull()
                } else {
                    null
                }

                if (resp.isSuccessful) {
                    val json = parsedObj ?: JSONObject().put("raw", rawBody)
                    return@withContext GlobalLinkResult.Success(parser(json), resp.code)
                }

                val errMsg = parsedObj?.optString("error", "")
                    ?.ifBlank { parsedObj.optString("message", "") }
                    ?.takeIf { it.isNotBlank() }
                    ?: "GLOBAL LINK HTTP ${resp.code}"

                val scrubbedErr = scrubSecrets(errMsg, token)
                Log.w(TAG, "GLOBAL LINK $method $pathAndQuery failed (${resp.code}): $scrubbedErr")
                return@withContext GlobalLinkResult.Failure(
                    message = scrubbedErr,
                    httpCode = resp.code,
                    isAuthError = resp.code == 401 || resp.code == 403
                )
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (t: Throwable) {
            val safeDetail = scrubSecrets(t.message ?: t.javaClass.simpleName, token)
            Log.w(TAG, "GLOBAL LINK network error on $pathAndQuery: $safeDetail")
            return@withContext GlobalLinkResult.Failure(
                message = "Unable to reach GLOBAL LINK AI DRIVER ($safeDetail).",
                isNetworkError = true
            )
        }
    }

    internal fun parseCapabilityRegistry(obj: JSONObject): GlobalLinkCapabilityRegistry {
        val integrationsArr = obj.optJSONArray("integrations") ?: JSONArray()
        val integrations = buildList {
            for (i in 0 until integrationsArr.length()) {
                val item = integrationsArr.optJSONObject(i) ?: continue
                val id = item.optString("id", item.optString("integration_id", "")).trim()
                if (id.isNotBlank()) {
                    val actArr = item.optJSONArray("actions")
                    val actNames = buildList {
                        if (actArr != null) {
                            for (j in 0 until actArr.length()) {
                                val a = actArr.opt(j)
                                when (a) {
                                    is String -> if (a.isNotBlank()) add(a)
                                    is JSONObject -> {
                                        val aid = a.optString("id", a.optString("action_id", a.optString("name", ""))).trim()
                                        if (aid.isNotBlank()) add(aid)
                                    }
                                }
                            }
                        }
                    }
                    add(
                        GlobalLinkIntegrationInfo(
                            id = id,
                            name = item.optString("name", id),
                            status = item.optString("status", "unknown"),
                            actions = actNames
                        )
                    )
                }
            }
        }

        val tools = mutableListOf<GlobalLinkToolDescriptor>()
        tools.addAll(parseToolDescriptors(obj.optJSONArray("tools")))
        tools.addAll(parseToolDescriptors(obj.optJSONArray("actions")))
        tools.addAll(parseToolDescriptors(obj.optJSONArray("mcp_tools")))
        // Also derive tool descriptors directly from integrations[].actions when flat tools list isn't populated
        integrations.forEach { integ ->
            integ.actions.forEach { actId ->
                if (tools.none { it.integrationId.equals(integ.id, true) && it.actionId.equals(actId, true) }) {
                    tools.add(
                        GlobalLinkToolDescriptor(
                            kind = "integration_action",
                            integrationId = integ.id,
                            actionId = actId,
                            toolName = "${integ.id}.$actId",
                            description = "${integ.name}: $actId"
                        )
                    )
                }
            }
        }

        val neliCmds = buildList {
            val arr = obj.optJSONArray("neliplay_commands")
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val item = arr.opt(i)
                    when (item) {
                        is String -> if (item.isNotBlank()) add(item)
                        is JSONObject -> {
                            val n = item.optString("command", item.optString("name", "")).trim()
                            if (n.isNotBlank()) add(n)
                        }
                    }
                }
            }
        }

        return GlobalLinkCapabilityRegistry(
            integrations = integrations,
            tools = tools,
            neliPlayCommands = neliCmds
        )
    }

    private fun parseToolDescriptors(arr: JSONArray?): List<GlobalLinkToolDescriptor> {
        if (arr == null) return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val item = arr.optJSONObject(i) ?: continue
                val kind = item.optString("kind", "integration_action").trim()
                val integId = item.optString("integration_id", item.optString("integration", "")).trim()
                val actId = item.optString("action_id", item.optString("action", "")).trim()
                val tName = item.optString("tool_name", item.optString("name", "$integId.$actId")).trim()
                if (tName.isNotBlank() || actId.isNotBlank()) {
                    add(
                        GlobalLinkToolDescriptor(
                            kind = kind,
                            integrationId = integId,
                            actionId = actId.ifBlank { tName },
                            toolName = tName,
                            description = item.optString("description", "")
                        )
                    )
                }
            }
        }
    }

    internal fun parseRemoteCommand(obj: JSONObject): GlobalLinkRemoteCommand? {
        val cmdId = obj.optString("id", obj.optString("command_id", "")).trim()
        val command = obj.optString("command", obj.optString("action", "")).trim()
        if (command.isBlank()) return null
        val paramsObj = obj.optJSONObject("params")
            ?: obj.optJSONObject("payload")
            ?: JSONObject()
        return GlobalLinkRemoteCommand(
            commandId = cmdId,
            targetDeviceId = obj.optString("target_device_id", obj.optString("device_id", "")).trim(),
            sourceDeviceId = obj.optString("source_device_id", "").trim(),
            command = command,
            params = paramsObj,
            status = obj.optString("status", "pending").trim()
        )
    }

    private fun jsonArrayToStrings(arr: JSONArray?): List<String> {
        if (arr == null) return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val v = arr.optString(i, "").trim()
                if (v.isNotBlank()) add(v)
            }
        }
    }

    private fun jsonObjectToStringMap(obj: JSONObject): Map<String, String> {
        val out = linkedMapOf<String, String>()
        val keys = obj.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            out[k] = obj.opt(k)?.toString().orEmpty()
        }
        return out
    }

    companion object {
        private const val TAG = "GlobalLinkApiClient"
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

        val sharedHttpClient: OkHttpClient by lazy {
            OkHttpClient.Builder()
                .connectionPool(ConnectionPool(8, 5, TimeUnit.MINUTES))
                .connectTimeout(10, TimeUnit.SECONDS)
                .readTimeout(25, TimeUnit.SECONDS)
                .writeTimeout(15, TimeUnit.SECONDS)
                .pingInterval(25, TimeUnit.SECONDS)
                .build()
        }

        val defaultInstance: GlobalLinkApiClient by lazy { GlobalLinkApiClient() }

        fun normalizeToken(raw: String?): String {
            val cleaned = raw.orEmpty().trim().trim('"', '\'').trim()
            return if (cleaned.isBlank() ||
                cleaned.equals("YOUR_GLOBAL_LINK_CLIENT_TOKEN", ignoreCase = true) ||
                cleaned.equals("null", ignoreCase = true)
            ) {
                ""
            } else {
                cleaned
            }
        }

        fun resolveConfiguredBaseUrl(): String {
            val fromConfig = runCatching { BuildConfig.GLOBAL_LINK_BASE_URL }.getOrDefault("")
                .trim().trim('"', '\'').trimEnd('/')
            return if (fromConfig.startsWith("https://", ignoreCase = true) ||
                fromConfig.startsWith("http://localhost", ignoreCase = true) ||
                fromConfig.startsWith("http://127.0.0.1", ignoreCase = true)
            ) {
                fromConfig
            } else {
                GlobalLinkEndpoints.PRODUCTION_BASE_URL
            }
        }

        fun resolveConfiguredClientToken(): String {
            val fromConfig = runCatching { BuildConfig.GLOBAL_LINK_CLIENT_TOKEN }.getOrDefault("")
            return normalizeToken(fromConfig)
        }

        fun scrubSecrets(text: String, token: String): String {
            var safe = text
            if (token.isNotBlank()) {
                safe = safe.replace(token, "[REDACTED]")
            }
            safe = safe.replace(Regex("glc_[A-Za-z0-9_\\-]{8,}"), "[REDACTED_TOKEN]")
            return safe
        }
    }
}
