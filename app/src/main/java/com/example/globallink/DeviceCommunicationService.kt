package com.example.globallink

import android.content.Context
import android.os.Build
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONObject
import java.util.Collections
import java.util.concurrent.atomic.AtomicInteger

enum class DeviceConnectionState {
    DISCONNECTED,
    CONNECTING,
    CONNECTED,
    RECONNECTING,
    REVOKED,
    ERROR
}

data class DeviceCommunicationSnapshot(
    val deviceId: String = "",
    val deviceName: String = "",
    val deviceType: String = "android",
    val isRegistered: Boolean = false,
    val isPaired: Boolean = false,
    val isRevoked: Boolean = false,
    val connectionState: DeviceConnectionState = DeviceConnectionState.DISCONNECTED,
    val activePairingTicket: GlobalLinkPairingTicket? = null,
    val lastHeartbeatAtMs: Long = 0L,
    val lastCommandSummary: String = "",
    val lastError: String? = null
)

/**
 * Real GLP v1.0 Device Communication & Android TV Remote Command Receiver for NeliPlay.
 *
 * Supports:
 * - Device registration (`POST /api/v1/devices/register`) for Mobile (`android`) and Android TV (`android_tv`)
 * - QR pairing ticket issuance (`POST /api/v1/devices/pair/issue`) & 6-digit code confirmation (`POST /api/v1/devices/pair/confirm`)
 * - Periodic heartbeat (`POST /api/v1/devices/heartbeat`) with real implemented capabilities
 * - Real WebSocket (`wss://<host>/ws?device_id=<id>`) authenticated via `Authorization: Bearer <token>`
 *   HTTP upgrade header (permanent tokens are NEVER placed in WebSocket query strings)
 * - Automatic exponential-backoff reconnection + device revocation (`POST /api/v1/devices/{id}/unpair`)
 * - Authenticated Android TV command receiver (`ack` -> real execution via [PlaybackService] -> real `result`)
 */
class DeviceCommunicationService(
    private val context: Context,
    private val apiClient: GlobalLinkApiClient = GlobalLinkApiClient.defaultInstance,
    private val playbackService: PlaybackService,
    private val isAndroidTv: Boolean
) {
    private val appContext = context.applicationContext
    private val prefs by lazy {
        appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _state = MutableStateFlow(loadInitialSnapshot())
    val state: StateFlow<DeviceCommunicationSnapshot> = _state.asStateFlow()

    @Volatile
    private var activeWebSocket: WebSocket? = null
    private var heartbeatJob: Job? = null
    private var reconnectJob: Job? = null
    private var commandPollJob: Job? = null
    private val reconnectAttempt = AtomicInteger(0)
    private val processedCommandIds = Collections.synchronizedSet(LinkedHashSet<String>())

    private fun loadInitialSnapshot(): DeviceCommunicationSnapshot {
        val savedId = prefs.getString(KEY_DEVICE_ID, "").orEmpty().trim()
        val defaultName = buildDefaultDeviceName(isAndroidTv)
        val savedName = prefs.getString(KEY_DEVICE_NAME, defaultName).orEmpty().ifBlank { defaultName }
        val savedPaired = prefs.getBoolean(KEY_DEVICE_PAIRED, false)
        val savedRevoked = prefs.getBoolean(KEY_DEVICE_REVOKED, false)
        return DeviceCommunicationSnapshot(
            deviceId = savedId,
            deviceName = savedName,
            deviceType = if (isAndroidTv) "android_tv" else "android",
            isRegistered = savedId.isNotBlank() && !savedRevoked,
            isPaired = savedPaired && !savedRevoked,
            isRevoked = savedRevoked,
            connectionState = if (savedRevoked) DeviceConnectionState.REVOKED else DeviceConnectionState.DISCONNECTED
        )
    }

    suspend fun registerDevice(customName: String? = null): GlobalLinkResult<GlobalLinkDevice> {
        val name = customName?.trim()?.takeIf { it.isNotBlank() } ?: buildDefaultDeviceName(isAndroidTv)
        val deviceType = if (isAndroidTv) "android_tv" else "android"
        val permissions = listOf("devices:read", "devices:command", "device:report", "media:playback", "media:navigate")
        val res = apiClient.registerDevice(
            name = name,
            deviceType = deviceType,
            permissions = permissions,
            capabilities = PlaybackService.SUPPORTED_CAPABILITIES
        )
        when (res) {
            is GlobalLinkResult.Success -> {
                val dev = res.data
                prefs.edit()
                    .putString(KEY_DEVICE_ID, dev.id)
                    .putString(KEY_DEVICE_NAME, dev.name)
                    .putBoolean(KEY_DEVICE_PAIRED, dev.paired)
                    .putBoolean(KEY_DEVICE_REVOKED, false)
                    .apply()
                _state.value = _state.value.copy(
                    deviceId = dev.id,
                    deviceName = dev.name,
                    deviceType = deviceType,
                    isRegistered = true,
                    isPaired = dev.paired,
                    isRevoked = false,
                    lastError = null
                )
            }
            is GlobalLinkResult.Failure -> {
                _state.value = _state.value.copy(
                    connectionState = DeviceConnectionState.ERROR,
                    lastError = res.message
                )
            }
        }
        return res
    }

    suspend fun issueQrPairing(): GlobalLinkResult<GlobalLinkPairingTicket> {
        var deviceId = _state.value.deviceId
        if (deviceId.isBlank() || _state.value.isRevoked) {
            val reg = registerDevice()
            if (reg is GlobalLinkResult.Failure) return reg
            deviceId = (reg as GlobalLinkResult.Success).data.id
        }
        val res = apiClient.issuePairingQr(deviceId)
        when (res) {
            is GlobalLinkResult.Success -> {
                _state.value = _state.value.copy(
                    activePairingTicket = res.data,
                    lastError = null
                )
            }
            is GlobalLinkResult.Failure -> {
                _state.value = _state.value.copy(lastError = res.message)
            }
        }
        return res
    }

    suspend fun confirmPairingCode(
        pairingCode: String,
        setDefault: Boolean = true
    ): GlobalLinkResult<GlobalLinkDevice> {
        val clean = pairingCode.trim()
        if (clean.length < 4) {
            return GlobalLinkResult.Failure("Please enter a valid 6-digit pairing code.")
        }
        val res = apiClient.confirmPairing(clean, setDefault = setDefault)
        when (res) {
            is GlobalLinkResult.Success -> {
                val dev = res.data
                prefs.edit()
                    .putBoolean(KEY_DEVICE_PAIRED, true)
                    .putBoolean(KEY_DEVICE_REVOKED, false)
                    .apply()
                _state.value = _state.value.copy(
                    isPaired = true,
                    isRevoked = false,
                    activePairingTicket = null,
                    lastError = null
                )
                if (dev.id.isNotBlank() && _state.value.deviceId.isBlank()) {
                    prefs.edit().putString(KEY_DEVICE_ID, dev.id).apply()
                    _state.value = _state.value.copy(deviceId = dev.id, isRegistered = true)
                }
                connectRealtime()
            }
            is GlobalLinkResult.Failure -> {
                _state.value = _state.value.copy(lastError = res.message)
            }
        }
        return res
    }

    suspend fun revokeAndUnpair(): GlobalLinkResult<JSONObject> {
        val deviceId = _state.value.deviceId
        disconnectRealtime()
        val result = if (deviceId.isNotBlank() && apiClient.hasValidClientToken()) {
            apiClient.unpairDevice(deviceId)
        } else {
            GlobalLinkResult.Success(JSONObject().put("unpaired", true))
        }
        prefs.edit()
            .putBoolean(KEY_DEVICE_PAIRED, false)
            .putBoolean(KEY_DEVICE_REVOKED, true)
            .apply()
        _state.value = _state.value.copy(
            isPaired = false,
            isRegistered = false,
            isRevoked = true,
            activePairingTicket = null,
            connectionState = DeviceConnectionState.REVOKED,
            lastError = null
        )
        return result
    }

    fun startIfConfigured() {
        if (!apiClient.hasValidClientToken()) return
        if (_state.value.isRevoked) return
        scope.launch {
            if (_state.value.deviceId.isBlank()) {
                val reg = registerDevice()
                if (reg is GlobalLinkResult.Failure) return@launch
            }
            connectRealtime()
        }
    }

    fun connectRealtime() {
        val snap = _state.value
        if (snap.isRevoked || snap.deviceId.isBlank()) return
        val token = apiClient.currentBearerTokenOrEmpty()
        if (token.isBlank()) {
            _state.value = snap.copy(
                connectionState = DeviceConnectionState.ERROR,
                lastError = "GLOBAL LINK client token not configured."
            )
            return
        }

        reconnectJob?.cancel()
        activeWebSocket?.close(1000, "reconnecting")
        activeWebSocket = null

        _state.value = _state.value.copy(
            connectionState = if (reconnectAttempt.get() > 0) DeviceConnectionState.RECONNECTING else DeviceConnectionState.CONNECTING,
            lastError = null
        )

        val wsUrl = apiClient.buildWebSocketUrl(snap.deviceId)
        val request = Request.Builder()
            .url(wsUrl)
            .header("Authorization", "Bearer $token")
            .header("X-GLP-Device-Id", snap.deviceId)
            .build()

        activeWebSocket = GlobalLinkApiClient.sharedHttpClient.newWebSocket(
            request,
            object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) {
                    reconnectAttempt.set(0)
                    _state.value = _state.value.copy(
                        connectionState = DeviceConnectionState.CONNECTED,
                        lastError = null
                    )
                    startHeartbeatLoop()
                    startCommandSafetyPollLoop()
                }

                override fun onMessage(webSocket: WebSocket, text: String) {
                    scope.launch {
                        handleIncomingRawWebSocketPayload(text)
                    }
                }

                override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                    webSocket.close(1000, null)
                }

                override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                    if (activeWebSocket === webSocket) {
                        activeWebSocket = null
                    }
                    if (!_state.value.isRevoked && code != 1000) {
                        scheduleReconnect("WebSocket closed ($code)")
                    } else if (!_state.value.isRevoked) {
                        _state.value = _state.value.copy(connectionState = DeviceConnectionState.DISCONNECTED)
                    }
                }

                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                    if (activeWebSocket === webSocket) {
                        activeWebSocket = null
                    }
                    val safeMsg = GlobalLinkApiClient.scrubSecrets(
                        t.message ?: t.javaClass.simpleName,
                        token
                    )
                    Log.w(TAG, "GLOBAL LINK WebSocket failure: $safeMsg")
                    if (!_state.value.isRevoked) {
                        scheduleReconnect(safeMsg)
                    }
                }
            }
        )
    }

    fun disconnectRealtime() {
        reconnectJob?.cancel()
        heartbeatJob?.cancel()
        commandPollJob?.cancel()
        activeWebSocket?.close(1000, "client_disconnect")
        activeWebSocket = null
        if (!_state.value.isRevoked) {
            _state.value = _state.value.copy(connectionState = DeviceConnectionState.DISCONNECTED)
        }
    }

    private fun scheduleReconnect(reason: String) {
        if (_state.value.isRevoked) return
        val attempt = reconnectAttempt.incrementAndGet()
        val backoffMs = (2_000L * (1L shl (attempt - 1).coerceAtMost(4))).coerceAtMost(30_000L)
        _state.value = _state.value.copy(
            connectionState = DeviceConnectionState.RECONNECTING,
            lastError = "Reconnecting to GLOBAL LINK ($reason)..."
        )
        reconnectJob?.cancel()
        reconnectJob = scope.launch {
            delay(backoffMs)
            if (!_state.value.isRevoked && apiClient.hasValidClientToken()) {
                connectRealtime()
            }
        }
    }

    private fun startHeartbeatLoop() {
        heartbeatJob?.cancel()
        heartbeatJob = scope.launch {
            while (isActive && !_state.value.isRevoked) {
                val devId = _state.value.deviceId
                if (devId.isNotBlank()) {
                    val res = apiClient.sendHeartbeat(devId, PlaybackService.SUPPORTED_CAPABILITIES)
                    if (res is GlobalLinkResult.Success) {
                        _state.value = _state.value.copy(lastHeartbeatAtMs = System.currentTimeMillis())
                    }
                }
                delay(45_000L)
            }
        }
    }

    private fun startCommandSafetyPollLoop() {
        commandPollJob?.cancel()
        commandPollJob = scope.launch {
            while (isActive && !_state.value.isRevoked) {
                val devId = _state.value.deviceId
                if (devId.isNotBlank()) {
                    val res = apiClient.listDeviceCommands(devId)
                    if (res is GlobalLinkResult.Success) {
                        res.data
                            .filter { it.status.equals("pending", true) || it.status.equals("queued", true) || it.status.equals("dispatched", true) }
                            .forEach { cmd ->
                                processIncomingCommand(cmd)
                            }
                    }
                }
                delay(12_000L)
            }
        }
    }

    internal suspend fun handleIncomingRawWebSocketPayload(rawJson: String): NeliPlayActionResult? {
        val obj = runCatching { JSONObject(rawJson) }.getOrNull() ?: return null
        val type = obj.optString("type", "").lowercase()
        val cmdObj = when {
            obj.has("command") && obj.optJSONObject("command") != null -> obj.optJSONObject("command")
            obj.has("payload") && obj.optJSONObject("payload")?.has("command") == true -> obj.optJSONObject("payload")
            obj.has("command") || type.contains("command") || type == "neliplay.command" -> obj
            else -> null
        } ?: return null

        val parsed = apiClient.parseRemoteCommand(cmdObj) ?: return null
        return processIncomingCommand(parsed)
    }

    /**
     * Authoritative Android TV / Mobile remote command pipeline:
     * 1. Validate device authorization & non-revoked status.
     * 2. Validate command ID deduplication & target device match.
     * 3. Send real receipt acknowledgement (`POST /api/v1/commands/{id}/ack`).
     * 4. Execute actual operation through [PlaybackService] on the Main thread.
     * 5. Report real execution result (`POST /api/v1/commands/{id}/result`) — NEVER fake success.
     */
    suspend fun processIncomingCommand(cmd: GlobalLinkRemoteCommand): NeliPlayActionResult {
        val snap = _state.value
        if (snap.isRevoked) {
            val err = NeliPlayActionResult(false, "Device has been unpaired/revoked.", error = "device_revoked")
            if (cmd.commandId.isNotBlank()) {
                apiClient.reportCommandResult(cmd.commandId, ok = false, error = err.error)
            }
            return err
        }

        if (cmd.targetDeviceId.isNotBlank() &&
            snap.deviceId.isNotBlank() &&
            !cmd.targetDeviceId.equals(snap.deviceId, ignoreCase = true)
        ) {
            return NeliPlayActionResult(false, "Command addressed to another device.", error = "device_mismatch")
        }

        if (cmd.commandId.isNotBlank() && !processedCommandIds.add(cmd.commandId)) {
            return NeliPlayActionResult(true, "Duplicate command already processed.", data = JSONObject().put("duplicate", true))
        }
        if (processedCommandIds.size > 200) {
            val first = processedCommandIds.firstOrNull()
            if (first != null) processedCommandIds.remove(first)
        }

        val normalizedCmd = cmd.command.trim().lowercase()
        val isSupported = PlaybackService.SUPPORTED_CAPABILITIES.any { it.equals(normalizedCmd, true) } ||
            normalizedCmd in setOf("play_channel", "search_series", "search", "forward", "rewind", "backward", "open_home", "open_movies", "open_discovery", "open_library", "open_search", "live_tv", "playback_status", "status")
        if (!isSupported) {
            val invalid = NeliPlayActionResult(false, "Unsupported command '$normalizedCmd'.", error = "unsupported_command")
            if (cmd.commandId.isNotBlank()) {
                apiClient.reportCommandResult(cmd.commandId, ok = false, error = invalid.error)
            }
            return invalid
        }

        if (cmd.commandId.isNotBlank()) {
            apiClient.ackCommand(
                commandId = cmd.commandId,
                note = "Received by ${if (isAndroidTv) "NeliPlay Android TV" else "NeliPlay Mobile"}"
            )
        }

        val executionResult = withContext(Dispatchers.Main.immediate) {
            playbackService.executeAuthorizedCommand(normalizedCmd, cmd.params)
        }

        _state.value = _state.value.copy(
            lastCommandSummary = "${cmd.command}: ${executionResult.summary}"
        )

        if (cmd.commandId.isNotBlank()) {
            apiClient.reportCommandResult(
                commandId = cmd.commandId,
                ok = executionResult.ok,
                result = executionResult.data,
                error = executionResult.error
            )
        }
        return executionResult
    }

    companion object {
        private const val TAG = "GlobalLinkDeviceComm"
        private const val PREFS_NAME = "neli_global_link_device_v1"
        private const val KEY_DEVICE_ID = "device_id"
        private const val KEY_DEVICE_NAME = "device_name"
        private const val KEY_DEVICE_PAIRED = "device_paired"
        private const val KEY_DEVICE_REVOKED = "device_revoked"

        fun buildDefaultDeviceName(isAndroidTv: Boolean): String {
            val model = Build.MODEL?.takeIf { it.isNotBlank() } ?: if (isAndroidTv) "Android TV" else "Android"
            return if (isAndroidTv) "NeliPlay TV ($model)" else "NeliPlay Mobile ($model)"
        }
    }
}
