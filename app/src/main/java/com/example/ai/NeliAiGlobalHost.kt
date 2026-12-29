package com.example.ai

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.util.Base64
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.LinkOff
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.example.globallink.DeviceCommunicationService
import com.example.globallink.DeviceConnectionState
import com.example.globallink.GlobalLinkApiClient
import com.example.globallink.GlobalLinkConversationMessage
import com.example.globallink.NeliAiPersonalityMode
import com.example.globallink.NeliPlayAppActionHost
import com.example.globallink.PlaybackService
import com.example.model.LiveChannel
import com.example.model.MediaContent
import com.example.player.LivePlayerController
import com.example.ui.NeliViewModel
import com.example.ui.components.BottomNavTab
import com.example.ui.theme.NeliBorder
import com.example.ui.theme.NeliGenreCyan
import com.example.ui.theme.NeliMagenta
import com.example.ui.theme.NeliSurface
import com.example.ui.theme.NeliTextPrimary
import com.example.ui.theme.NeliTextSecondary
import kotlinx.coroutines.launch

/**
 * Rebuilt Neli AI Assistant & GLOBAL LINK Device Host mounted inside [com.example.NeliApp].
 *
 * - Runs completely on GLOBAL LINK AI DRIVER (zero legacy AI brain or local AI memory).
 * - Connects live Android TV / Mobile [DeviceCommunicationService] so FRIDAY remote commands
 *   arrive over WebSocket, execute on the real player/navigation, and report honest acknowledgements.
 * - Supports Voice-First input, Text input, 3 Personality Modes (Friendly, Business & Focus,
 *   Study & Notebook), shared conversation threads, and QR/6-digit FRIDAY Device Pairing.
 */
@Composable
fun NeliAiGlobalHost(
    isOpen: Boolean,
    onSetOpen: (Boolean) -> Unit,
    neliViewModel: NeliViewModel,
    activeChannel: LiveChannel?,
    playerController: LivePlayerController?,
    isSmartTv: Boolean,
    isPremiumActive: Boolean,
    onPlayChannel: (LiveChannel) -> Unit,
    onClosePlayer: () -> Unit,
    onOpenPremium: () -> Unit = {},
    onAiActiveInPlayerChanged: (Boolean) -> Unit = {},
    assistVoiceTriggerTick: Int = 0
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val liveChannels by neliViewModel.liveChannels.collectAsState()
    val mediaCatalog by neliViewModel.mediaCatalog.collectAsState()

    val playbackService = remember(context) { PlaybackService(context.applicationContext) }
    val aiController = remember(context) {
        NeliAiGlobalLinkController(
            context = context.applicationContext,
            apiClient = GlobalLinkApiClient.defaultInstance,
            playbackService = playbackService
        )
    }
    val deviceCommService = remember(context, isSmartTv) {
        DeviceCommunicationService(
            context = context.applicationContext,
            apiClient = GlobalLinkApiClient.defaultInstance,
            playbackService = playbackService,
            isAndroidTv = isSmartTv
        )
    }

    // Bind live NeliPlay app capabilities to PlaybackService so both Neli AI tools & FRIDAY TV commands execute for real
    DisposableEffect(activeChannel, playerController, liveChannels, mediaCatalog) {
        playbackService.actionHost = object : NeliPlayAppActionHost {
            override fun getActivePlayerController(): LivePlayerController? = playerController
            override fun getActiveChannel(): LiveChannel? = activeChannel
            override fun getLiveChannels(): List<LiveChannel> = liveChannels
            override fun getMediaCatalog(): List<MediaContent> = mediaCatalog
            override fun playChannel(channel: LiveChannel) = onPlayChannel(channel)
            override fun openMediaDetails(mediaId: String) = neliViewModel.openMediaDetails(mediaId)
            override fun playMedia(media: MediaContent, episodeIndex: Int?): Boolean {
                if (media.isSeries) {
                    val seriesEpisodes = com.example.data.MediaContentRepository.episodesCatalog.value
                        .filter { it.seriesId == media.id }
                        .sortedWith(compareBy({ it.seasonNumber }, { it.episodeNumber }))
                    val ep = if (episodeIndex != null) {
                        seriesEpisodes.getOrNull(episodeIndex) ?: seriesEpisodes.firstOrNull()
                    } else {
                        seriesEpisodes.firstOrNull()
                    }
                    if (ep != null && (ep.streamUrl.isNotBlank() || ep.youtubeVideoId.isNotBlank())) {
                        onPlayChannel(ep.toPlayableChannel(media.title))
                        return true
                    }
                }
                if (media.streamUrl.isBlank() && media.youtubeVideoId.isBlank()) {
                    neliViewModel.openMediaDetails(media.id)
                    return true
                }
                onPlayChannel(media.toPlayableChannel())
                return true
            }
            override fun closePlayer() = onClosePlayer()
            override fun navigateToTab(tab: BottomNavTab) = neliViewModel.selectTab(tab)
        }
        onDispose { }
    }

    // Start real GLOBAL LINK device communication (heartbeat + WebSocket command receiver) automatically
    DisposableEffect(deviceCommService) {
        deviceCommService.startIfConfigured()
        onDispose {
            deviceCommService.disconnectRealtime()
        }
    }

    val aiState by aiController.uiState.collectAsState()
    val deviceState by deviceCommService.state.collectAsState()

    var inputText by remember { mutableStateOf("") }
    var showPairingPanel by remember { mutableStateOf(false) }
    var pairingCodeInput by remember { mutableStateOf("") }
    var voiceStatusBanner by remember { mutableStateOf("") }

    // Hardware Android SpeechRecognizer + TextToSpeech I/O wrapper (no local AI brain)
    val voiceController = remember(context) {
        NeliAiVoiceController(
            context = context,
            onRecognizedQuery = { finalTranscript ->
                voiceStatusBanner = ""
                if (finalTranscript.isNotBlank()) {
                    scope.launch {
                        aiController.sendMessage(finalTranscript) { reply ->
                            if (aiController.uiState.value.voiceRepliesEnabled) {
                                voiceControllerSpeakSafe(context, reply)
                            }
                        }
                    }
                }
            }
        )
    }

    val voiceState by voiceController.voiceState.collectAsState()
    val isListening = voiceState is NeliAiVoiceState.Listening

    LaunchedEffect(voiceState) {
        when (val st = voiceState) {
            is NeliAiVoiceState.Listening -> {
                if (st.partialText.isNotBlank()) voiceStatusBanner = st.partialText
            }
            is NeliAiVoiceState.Notice -> {
                voiceStatusBanner = st.message
            }
            is NeliAiVoiceState.Idle -> {
                voiceStatusBanner = ""
            }
            else -> Unit
        }
    }

    DisposableEffect(voiceController) {
        onDispose {
            voiceController.release()
        }
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            voiceController.startListening()
        } else {
            voiceStatusBanner = "Microphone permission is required for voice commands."
        }
    }

    fun triggerVoiceCapture() {
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (granted) {
            if (isListening) voiceController.stopListening() else voiceController.startListening()
        } else {
            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    LaunchedEffect(isOpen) {
        onAiActiveInPlayerChanged(isOpen && activeChannel != null)
        if (isOpen) {
            aiController.initializeSession()
        }
    }

    LaunchedEffect(assistVoiceTriggerTick) {
        if (assistVoiceTriggerTick > 0) {
            onSetOpen(true)
            triggerVoiceCapture()
        }
    }

    if (isOpen) {
        BackHandler {
            if (showPairingPanel) {
                showPairingPanel = false
            } else {
                onSetOpen(false)
            }
        }
    }

    AnimatedVisibility(
        visible = isOpen,
        enter = fadeIn() + slideInVertically(initialOffsetY = { it / 6 }),
        exit = fadeOut() + slideOutVertically(targetOffsetY = { it / 6 })
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.72f))
                .clickable { onSetOpen(false) }
                .testTag("neli_ai_global_overlay")
        ) {
            Surface(
                modifier = Modifier
                    .align(if (isSmartTv) Alignment.CenterEnd else Alignment.BottomCenter)
                    .then(
                        if (isSmartTv) {
                            Modifier
                                .widthIn(max = 520.dp)
                                .fillMaxHeight()
                                .padding(16.dp)
                        } else {
                            Modifier
                                .fillMaxWidth()
                                .widthIn(max = 620.dp)
                                .fillMaxHeight(0.86f)
                        }
                    )
                    .clickable(enabled = false) {}
                    .imePadding()
                    .windowInsetsPadding(WindowInsets.navigationBars)
                    .testTag("neli_ai_global_panel"),
                shape = if (isSmartTv) RoundedCornerShape(24.dp) else RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 6.dp,
                border = BorderStroke(1.dp, NeliBorder.copy(alpha = 0.7f))
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 16.dp, vertical = 14.dp)
                ) {
                    // ── Header ───────────────────────────────────────────────────────
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(CircleShape)
                                    .background(
                                        Brush.linearGradient(listOf(NeliMagenta, NeliGenreCyan))
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.AutoAwesome,
                                    contentDescription = "Neli AI",
                                    tint = Color.White,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            Column {
                                Text(
                                    text = "Neli AI",
                                    color = NeliTextPrimary,
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = if (aiState.isAuthenticated) {
                                        aiState.activeProviderLabel
                                    } else {
                                        "Powered by GLOBAL LINK AI DRIVER"
                                    },
                                    color = if (aiState.isAuthenticated) NeliGenreCyan else NeliTextSecondary,
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                onClick = { aiController.toggleVoiceReplies() },
                                modifier = Modifier.testTag("neli_ai_voice_reply_toggle")
                            ) {
                                Icon(
                                    imageVector = if (aiState.voiceRepliesEnabled) Icons.Default.VolumeUp else Icons.Default.VolumeOff,
                                    contentDescription = "Toggle voice replies",
                                    tint = if (aiState.voiceRepliesEnabled) NeliGenreCyan else NeliTextSecondary,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                            IconButton(
                                onClick = { showPairingPanel = !showPairingPanel },
                                modifier = Modifier.testTag("neli_ai_device_pairing_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.QrCode2,
                                    contentDescription = "Device and FRIDAY pairing",
                                    tint = if (showPairingPanel || deviceState.connectionState == DeviceConnectionState.CONNECTED) {
                                        NeliGenreCyan
                                    } else {
                                        NeliTextSecondary
                                    },
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                            IconButton(
                                onClick = { aiController.startNewConversation() },
                                modifier = Modifier.testTag("neli_ai_new_chat_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Add,
                                    contentDescription = "New shared conversation",
                                    tint = NeliTextPrimary,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                            IconButton(
                                onClick = { onSetOpen(false) },
                                modifier = Modifier.testTag("neli_ai_close_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = "Close Neli AI",
                                    tint = NeliTextPrimary,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    // ── 3 Selectable Personality Modes ───────────────────────────────
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        NeliAiPersonalityMode.entries.forEach { mode ->
                            val selected = aiState.personalityMode == mode
                            Surface(
                                onClick = { aiController.selectPersonalityMode(mode) },
                                shape = RoundedCornerShape(999.dp),
                                color = if (selected) NeliMagenta.copy(alpha = 0.22f) else NeliSurface,
                                border = BorderStroke(
                                    width = 1.dp,
                                    color = if (selected) NeliMagenta else NeliBorder
                                ),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("neli_ai_mode_${mode.id}")
                            ) {
                                Box(
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = mode.displayTitle,
                                        color = if (selected) Color.White else NeliTextSecondary,
                                        fontSize = 12.sp,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    // ── Connection Error Banner (Honest, Zero Silent Legacy Fallback) ─
                    if (!aiState.connectionError.isNullOrBlank()) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.28f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.65f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 10.dp)
                                .testTag("neli_ai_connection_error_banner")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = aiState.connectionError.orEmpty(),
                                    color = Color(0xFFFFB4AB),
                                    fontSize = 12.sp,
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(
                                    onClick = { aiController.initializeSession() },
                                    modifier = Modifier.testTag("neli_ai_retry_connection_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Refresh,
                                        contentDescription = "Retry GLOBAL LINK connection",
                                        tint = Color.White,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }
                    }

                    // ── Main Content: Either Pairing Panel or Live Chat Feed ─────────
                    if (showPairingPanel) {
                        DevicePairingPanel(
                            deviceState = deviceState,
                            isSmartTv = isSmartTv,
                            pairingCodeInput = pairingCodeInput,
                            onPairingCodeChange = { pairingCodeInput = it },
                            onRegisterAndIssueQr = {
                                scope.launch { deviceCommService.issueQrPairing() }
                            },
                            onConfirmCode = {
                                scope.launch {
                                    deviceCommService.confirmPairingCode(pairingCodeInput)
                                    pairingCodeInput = ""
                                }
                            },
                            onReconnect = { deviceCommService.connectRealtime() },
                            onUnpair = {
                                scope.launch { deviceCommService.revokeAndUnpair() }
                            },
                            modifier = Modifier.weight(1f)
                        )
                    } else {
                        val listState = rememberLazyListState()
                        LaunchedEffect(aiState.messages.size) {
                            if (aiState.messages.isNotEmpty()) {
                                listState.animateScrollToItem(aiState.messages.lastIndex)
                            }
                        }

                        if (aiState.messages.isEmpty()) {
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth(),
                                contentAlignment = Alignment.Center
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.padding(24.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.AutoAwesome,
                                        contentDescription = null,
                                        tint = NeliGenreCyan,
                                        modifier = Modifier.size(36.dp)
                                    )
                                    Text(
                                        text = "Ask Neli AI anything or control NeliPlay",
                                        color = NeliTextPrimary,
                                        fontSize = 16.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = "Connected to GLOBAL LINK AI DRIVER • ${aiState.personalityMode.displayTitle}",
                                        color = NeliTextSecondary,
                                        fontSize = 12.sp
                                    )
                                }
                            }
                        } else {
                            LazyColumn(
                                state = listState,
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth()
                                    .testTag("neli_ai_messages_list"),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                                contentPadding = PaddingValues(vertical = 8.dp)
                            ) {
                                items(aiState.messages, key = { it.id }) { msg ->
                                    AiMessageBubble(msg)
                                }
                            }
                        }

                        if (voiceStatusBanner.isNotBlank() || isListening) {
                            Text(
                                text = if (isListening) {
                                    "Listening... ${voiceStatusBanner.ifBlank { "Speak your command" }}"
                                } else {
                                    voiceStatusBanner
                                },
                                color = NeliGenreCyan,
                                fontSize = 12.sp,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp)
                            )
                        }

                        // ── Voice-First & Text Input Bar ─────────────────────────────
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            IconButton(
                                onClick = { triggerVoiceCapture() },
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(if (isListening) NeliMagenta else NeliSurface)
                                    .border(1.dp, if (isListening) NeliMagenta else NeliBorder, CircleShape)
                                    .testTag("neli_ai_mic_button")
                            ) {
                                Icon(
                                    imageVector = if (isListening) Icons.Default.MicOff else Icons.Default.Mic,
                                    contentDescription = if (isListening) "Stop voice input" else "Start voice input",
                                    tint = Color.White,
                                    modifier = Modifier.size(22.dp)
                                )
                            }

                            OutlinedTextField(
                                value = inputText,
                                onValueChange = { inputText = it },
                                placeholder = {
                                    Text(
                                        text = "Speak or type to Neli AI...",
                                        color = NeliTextSecondary,
                                        fontSize = 13.sp
                                    )
                                },
                                singleLine = true,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("neli_ai_message_input"),
                                shape = RoundedCornerShape(16.dp),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedContainerColor = NeliSurface,
                                    unfocusedContainerColor = NeliSurface,
                                    focusedBorderColor = NeliGenreCyan,
                                    unfocusedBorderColor = NeliBorder,
                                    focusedTextColor = NeliTextPrimary,
                                    unfocusedTextColor = NeliTextPrimary
                                ),
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                                keyboardActions = KeyboardActions(
                                    onSend = {
                                        val toSend = inputText.trim()
                                        if (toSend.isNotBlank() && !aiState.isSending) {
                                            inputText = ""
                                            scope.launch {
                                                aiController.sendMessage(toSend) { reply ->
                                                    if (aiController.uiState.value.voiceRepliesEnabled) {
                                                        voiceControllerSpeakSafe(context, reply)
                                                    }
                                                }
                                            }
                                        }
                                    }
                                )
                            )

                            IconButton(
                                onClick = {
                                    val toSend = inputText.trim()
                                    if (toSend.isNotBlank() && !aiState.isSending) {
                                        inputText = ""
                                        scope.launch {
                                            aiController.sendMessage(toSend) { reply ->
                                                if (aiController.uiState.value.voiceRepliesEnabled) {
                                                    voiceControllerSpeakSafe(context, reply)
                                                }
                                            }
                                        }
                                    }
                                },
                                enabled = !aiState.isSending && inputText.isNotBlank(),
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(NeliMagenta)
                                    .testTag("neli_ai_send_button")
                            ) {
                                if (aiState.isSending) {
                                    CircularProgressIndicator(
                                        color = Color.White,
                                        strokeWidth = 2.dp,
                                        modifier = Modifier.size(18.dp)
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Default.Send,
                                        contentDescription = "Send to Neli AI",
                                        tint = Color.White,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AiMessageBubble(msg: GlobalLinkConversationMessage) {
    val isUser = msg.role.equals("user", ignoreCase = true)
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start
    ) {
        Surface(
            shape = RoundedCornerShape(
                topStart = 16.dp,
                topEnd = 16.dp,
                bottomStart = if (isUser) 16.dp else 4.dp,
                bottomEnd = if (isUser) 4.dp else 16.dp
            ),
            color = if (isUser) NeliMagenta.copy(alpha = 0.25f) else NeliSurface,
            border = BorderStroke(
                1.dp,
                if (isUser) NeliMagenta.copy(alpha = 0.6f) else NeliBorder
            ),
            modifier = Modifier.widthIn(max = 460.dp)
        ) {
            Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                Text(
                    text = msg.content,
                    color = NeliTextPrimary,
                    fontSize = 14.sp,
                    lineHeight = 20.sp
                )
                if (!isUser && msg.provider.isNotBlank()) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "via ${msg.provider}",
                        color = NeliTextSecondary,
                        fontSize = 10.sp
                    )
                }
            }
        }
    }
}

@Composable
private fun DevicePairingPanel(
    deviceState: com.example.globallink.DeviceCommunicationSnapshot,
    isSmartTv: Boolean,
    pairingCodeInput: String,
    onPairingCodeChange: (String) -> Unit,
    onRegisterAndIssueQr: () -> Unit,
    onConfirmCode: () -> Unit,
    onReconnect: () -> Unit,
    onUnpair: () -> Unit,
    modifier: Modifier = Modifier
) {
    LazyColumn(
        modifier = modifier
            .fillMaxWidth()
            .testTag("neli_ai_device_pairing_panel"),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(vertical = 8.dp)
    ) {
        item {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = NeliSurface,
                border = BorderStroke(1.dp, NeliBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = if (isSmartTv) "Android TV ↔ FRIDAY Pairing" else "Mobile ↔ GLOBAL LINK Device",
                        color = NeliTextPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Device: ${deviceState.deviceName} (${deviceState.deviceType})",
                        color = NeliTextSecondary,
                        fontSize = 12.sp
                    )
                    Text(
                        text = "ID: ${deviceState.deviceId.ifBlank { "Not registered yet" }}",
                        color = NeliTextSecondary,
                        fontSize = 12.sp
                    )
                    Text(
                        text = "Realtime Status: ${deviceState.connectionState.name} • Paired: ${if (deviceState.isPaired) "Yes" else "No"}",
                        color = if (deviceState.connectionState == DeviceConnectionState.CONNECTED) NeliGenreCyan else NeliTextSecondary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    if (deviceState.lastCommandSummary.isNotBlank()) {
                        Text(
                            text = "Last Remote Command: ${deviceState.lastCommandSummary}",
                            color = NeliTextPrimary,
                            fontSize = 12.sp
                        )
                    }
                    if (!deviceState.lastError.isNullOrBlank()) {
                        Text(
                            text = deviceState.lastError.orEmpty(),
                            color = Color(0xFFFFB4AB),
                            fontSize = 12.sp
                        )
                    }
                }
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = onRegisterAndIssueQr,
                    colors = ButtonDefaults.buttonColors(containerColor = NeliMagenta),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("neli_ai_issue_qr_button")
                ) {
                    Text("Generate Pairing QR", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                }
                OutlinedButton(
                    onClick = onReconnect,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("neli_ai_reconnect_ws_button")
                ) {
                    Text("Reconnect", color = NeliTextPrimary, fontSize = 13.sp)
                }
            }
        }

        val ticket = deviceState.activePairingTicket
        if (ticket != null) {
            item {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = Color.White,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val qrBitmap = remember(ticket.qrPngDataUrl) {
                            decodeDataUrlBitmap(ticket.qrPngDataUrl)
                        }
                        if (qrBitmap != null) {
                            Image(
                                bitmap = qrBitmap.asImageBitmap(),
                                contentDescription = "GLOBAL LINK pairing QR code",
                                modifier = Modifier.size(180.dp)
                            )
                        }
                        Text(
                            text = "Pairing Code: ${ticket.pairingCode}",
                            color = Color(0xFF0E1529),
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Black
                        )
                        if (ticket.pairUri.isNotBlank()) {
                            Text(
                                text = ticket.pairUri,
                                color = Color(0xFF475569),
                                fontSize = 11.sp,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = pairingCodeInput,
                    onValueChange = onPairingCodeChange,
                    placeholder = { Text("Enter 6-digit FRIDAY code", color = NeliTextSecondary, fontSize = 12.sp) },
                    singleLine = true,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("neli_ai_pairing_code_input"),
                    shape = RoundedCornerShape(12.dp)
                )
                Button(
                    onClick = onConfirmCode,
                    enabled = pairingCodeInput.trim().length >= 4,
                    colors = ButtonDefaults.buttonColors(containerColor = NeliGenreCyan),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("neli_ai_confirm_pairing_button")
                ) {
                    Text("Confirm", color = Color(0xFF060B1A), fontWeight = FontWeight.Bold)
                }
            }
        }

        if (deviceState.isRegistered || deviceState.isPaired) {
            item {
                OutlinedButton(
                    onClick = onUnpair,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.7f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("neli_ai_unpair_device_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.LinkOff,
                        contentDescription = null,
                        tint = Color(0xFFFFB4AB),
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Unpair & Revoke Device", color = Color(0xFFFFB4AB))
                }
            }
        }
    }
}

private fun decodeDataUrlBitmap(dataUrl: String): android.graphics.Bitmap? {
    val clean = dataUrl.trim()
    if (clean.isBlank()) return null
    val base64Part = if (clean.contains(",")) clean.substringAfter(",") else clean
    return runCatching {
        val bytes = Base64.decode(base64Part, Base64.DEFAULT)
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
    }.getOrNull()
}

private fun voiceControllerSpeakSafe(context: android.content.Context, text: String) {
    // Lightweight one-shot TTS via Android TextToSpeech is handled safely if supported
    runCatching {
        var ttsRef: android.speech.tts.TextToSpeech? = null
        ttsRef = android.speech.tts.TextToSpeech(context.applicationContext) { status ->
            if (status == android.speech.tts.TextToSpeech.SUCCESS) {
                ttsRef?.speak(text.take(400), android.speech.tts.TextToSpeech.QUEUE_FLUSH, null, "neli_ai_reply")
            }
        }
    }
}
