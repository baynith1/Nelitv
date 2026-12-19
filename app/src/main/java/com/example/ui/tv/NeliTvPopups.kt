package com.example.ui.tv

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import com.example.ai.NeliAiVoiceController
import com.example.ai.NeliAiVoiceState
import com.example.ai.NeliMultilingualVoicePredictor
import com.example.ai.NeliVoicePredictionResult
import com.example.data.NeliAppUpdateManager
import com.example.data.UserLocationManager
import com.example.model.LiveChannel
import com.example.model.MediaContent
import com.example.ui.components.NeliQrCodeCanvas
import com.example.ui.theme.NeliGenreCyan
import com.example.ui.theme.NeliMagenta
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * In-app-only preference controlling Mobile "Me" page Neli AI Voice Search toggle.
 * On Android TV, in-app hands-free Neli AI is automatically enabled while the app is open.
 */
object NeliInAppVoiceSettings {
    private const val PREFS = "neli_in_app_voice_prefs"
    private const val KEY_MOBILE_VOICE_AI_ENABLED = "mobile_voice_ai_enabled"

    private val _mobileVoiceAiEnabled = MutableStateFlow(false)
    val mobileVoiceAiEnabled: StateFlow<Boolean> = _mobileVoiceAiEnabled.asStateFlow()

    @Volatile
    private var loaded = false

    fun ensureLoaded(context: Context) {
        if (loaded) return
        loaded = true
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        _mobileVoiceAiEnabled.value = prefs.getBoolean(KEY_MOBILE_VOICE_AI_ENABLED, false)
    }

    fun setMobileVoiceAiEnabled(context: Context, enabled: Boolean) {
        loaded = true
        _mobileVoiceAiEnabled.value = enabled
        context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_MOBILE_VOICE_AI_ENABLED, enabled)
            .apply()
    }
}

/**
 * Centered QR Code popup for Android TV top bar ("Scan • Install App"):
 * - Dynamically resolves the latest GitHub Release APK URL from [NeliAppUpdateManager].
 * - Displays crisp scannable QR code in center + version badge + D-pad focused Close button below.
 */
@Composable
fun NeliTvQrInstallPopup(
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val releaseInfo by NeliAppUpdateManager.releaseInfo.collectAsState()
    val closeFocusRequester = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        runCatching {
            NeliAppUpdateManager.checkForUpdates(context, triggeredByUser = false)
        }
        delay(120L)
        runCatching { closeFocusRequester.requestFocus() }
    }

    val qrTargetUrl = remember(releaseInfo.apkDownloadUrl, releaseInfo.releasePageUrl) {
        releaseInfo.apkDownloadUrl
            .takeIf { it.startsWith("https://", ignoreCase = true) }
            ?: NeliAppUpdateManager.DEFAULT_APK_DOWNLOAD_URL
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(dismissOnBackPress = true, dismissOnClickOutside = true)
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 420.dp)
                .clip(RoundedCornerShape(26.dp))
                .background(
                    Brush.verticalGradient(
                        listOf(Color(0xFF141828), Color(0xFF0A0D16))
                    )
                )
                .border(
                    width = 1.6.dp,
                    brush = Brush.linearGradient(GeminiFocusGradientColors),
                    shape = RoundedCornerShape(26.dp)
                )
                .padding(horizontal = 26.dp, vertical = 24.dp)
                .testTag("tv_qr_install_popup"),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.QrCode2,
                    contentDescription = "Install App QR",
                    tint = NeliGenreCyan,
                    modifier = Modifier.size(24.dp)
                )
                Text(
                    text = "Scan to Install NeliPlay",
                    color = Color.White,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.ExtraBold
                )
            }

            Text(
                text = "Point your phone camera at the QR code to download the latest official release (${releaseInfo.versionTag}) directly from GitHub.",
                color = Color(0xFFCBD5E1),
                fontSize = 13.sp,
                lineHeight = 18.sp,
                textAlign = TextAlign.Center
            )

            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(20.dp))
                    .background(Color.White)
                    .padding(14.dp)
                    .testTag("tv_qr_code_box"),
                contentAlignment = Alignment.Center
            ) {
                NeliQrCodeCanvas(
                    url = qrTargetUrl,
                    qrSize = 204.dp
                )
            }

            Text(
                text = "Latest GitHub Release • ${releaseInfo.versionTag}",
                color = NeliGenreCyan,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold
            )

            Button(
                onClick = onDismiss,
                colors = ButtonDefaults.buttonColors(containerColor = NeliMagenta),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .focusRequester(closeFocusRequester)
                    .tvButtonGrow(shape = RoundedCornerShape(14.dp), onClick = onDismiss)
                    .testTag("tv_qr_popup_close_button")
            ) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = "Close",
                    tint = Color.White,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Close",
                    color = Color.White,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.ExtraBold
                )
            }
        }
    }
}

/**
 * Centered Multilingual Noise-Cancelling Voice Popup for Android TV & Mobile Search:
 * - Hardware NoiseSuppressor + AcousticEchoCanceler + AutomaticGainControl (far-field ready).
 * - Live caption preview + instant fuzzy movie title reference correction (e.g. "spider day" -> "Spider-Man: Brand New Day").
 * - Silent immediate execution on final speech result + clean Close button below.
 */
@Composable
fun NeliVoiceMicPopup(
    mediaCatalog: List<MediaContent>,
    channels: List<LiveChannel>,
    isInPlayer: Boolean = false,
    onPredictionResolved: (NeliVoicePredictionResult) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val regionInfo by UserLocationManager.regionInfo.collectAsState()
    val closeFocusRequester = remember { FocusRequester() }
    var liveCaption by remember { mutableStateOf("") }
    var matchedReferenceTitle by remember { mutableStateOf("") }
    var statusText by remember { mutableStateOf("Listening... Speak a movie, series, or command") }
    var hasMicPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        )
    }

    val controller = remember(context) {
        NeliAiVoiceController(
            context = context,
            onRecognizedQuery = { transcript ->
                liveCaption = transcript
                val prediction = NeliMultilingualVoicePredictor.predict(
                    rawTranscript = transcript,
                    mediaCatalog = mediaCatalog,
                    channels = channels,
                    countryCode = regionInfo.countryCode,
                    isInPlayer = isInPlayer
                )
                matchedReferenceTitle = prediction.matchedMedia?.title
                    ?: prediction.matchedChannel?.name
                    ?: prediction.normalizedQuery
                onPredictionResolved(prediction)
                onDismiss()
            },
            onCommandWindowExpired = {
                statusText = "No speech detected — tap Speak Again or Close"
            }
        ).apply {
            voiceReplyEnabled = false // Silent fast execution — never interrupts audio
            voiceCancellationEnabled = true
            passiveWakeWordGateEnabled = false
        }
    }

    val voiceState by controller.voiceState.collectAsState()
    val canUseSystemVoiceIntent = remember(context) {
        NeliAiVoiceController.canLaunchSystemVoiceIntent(context)
    }
    var autoFallbackTriggered by remember { mutableStateOf(false) }

    val systemVoiceLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val matches = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS).orEmpty()
            val spoken = matches.firstOrNull { it.isNotBlank() }.orEmpty().trim()
            if (spoken.isNotBlank()) {
                liveCaption = spoken
                val prediction = NeliMultilingualVoicePredictor.predict(
                    rawTranscript = spoken,
                    mediaCatalog = mediaCatalog,
                    channels = channels,
                    countryCode = regionInfo.countryCode,
                    isInPlayer = isInPlayer
                )
                matchedReferenceTitle = prediction.matchedMedia?.title
                    ?: prediction.matchedChannel?.name
                    ?: prediction.normalizedQuery
                onPredictionResolved(prediction)
                onDismiss()
                return@rememberLauncherForActivityResult
            }
        }
        statusText = "Tap the Mic orb or System Mic to speak again"
    }

    fun launchSystemVoiceDialog() {
        runCatching {
            controller.stopListening()
            val preferredLang = NeliMultilingualVoicePredictor.getPrimaryLocaleTagForLocation()
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, preferredLang)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, preferredLang)
                putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak a movie, series, or command...")
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5)
            }
            systemVoiceLauncher.launch(intent)
        }.onFailure {
            statusText = "System voice prompt unavailable on this device"
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasMicPermission = granted
        if (granted) {
            statusText = "Listening... Speak clearly from anywhere"
            controller.startActiveCommandWindow(timeoutMs = 12_000L)
        } else if (canUseSystemVoiceIntent) {
            statusText = "Launching device voice microphone..."
            launchSystemVoiceDialog()
        } else {
            statusText = "Microphone permission is required for voice search"
        }
    }

    LaunchedEffect(hasMicPermission) {
        if (hasMicPermission) {
            controller.startActiveCommandWindow(timeoutMs = 12_000L)
        } else {
            permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    LaunchedEffect(voiceState) {
        when (val st = voiceState) {
            is NeliAiVoiceState.Listening -> {
                if (st.partialText.isNotBlank()) {
                    liveCaption = st.partialText
                    val preview = NeliMultilingualVoicePredictor.predict(
                        rawTranscript = st.partialText,
                        mediaCatalog = mediaCatalog,
                        channels = channels,
                        countryCode = regionInfo.countryCode,
                        isInPlayer = isInPlayer
                    )
                    matchedReferenceTitle = preview.matchedMedia?.title
                        ?: preview.matchedChannel?.name
                        ?: ""
                }
            }
            is NeliAiVoiceState.Thinking -> {
                statusText = "Understanding your request..."
            }
            is NeliAiVoiceState.Notice -> {
                statusText = st.message
                if (canUseSystemVoiceIntent && !autoFallbackTriggered) {
                    autoFallbackTriggered = true
                    launchSystemVoiceDialog()
                }
            }
            else -> Unit
        }
    }

    DisposableEffect(Unit) {
        onDispose { controller.release() }
    }

    val infiniteTransition = rememberInfiniteTransition(label = "neli_mic_popup_pulse")
    val isListeningNow = voiceState is NeliAiVoiceState.Listening
    val orbScale by infiniteTransition.animateFloat(
        initialValue = 1.0f,
        targetValue = if (isListeningNow) 1.15f else 1.04f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = if (isListeningNow) 520 else 1_200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "neli_mic_orb_scale"
    )

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(dismissOnBackPress = true, dismissOnClickOutside = true)
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 460.dp)
                .clip(RoundedCornerShape(28.dp))
                .background(
                    Brush.verticalGradient(listOf(Color(0xFF14182A), Color(0xFF090C15)))
                )
                .border(
                    width = 1.8.dp,
                    brush = Brush.linearGradient(GeminiFocusGradientColors),
                    shape = RoundedCornerShape(28.dp)
                )
                .padding(horizontal = 24.dp, vertical = 24.dp)
                .testTag("neli_voice_mic_popup"),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                text = "Neli Voice AI",
                color = Color.White,
                fontSize = 20.sp,
                fontWeight = FontWeight.ExtraBold
            )

            Box(
                modifier = Modifier
                    .size(86.dp)
                    .scale(orbScale)
                    .clip(CircleShape)
                    .background(
                        Brush.radialGradient(
                            listOf(NeliGenreCyan, NeliMagenta, Color(0xFF7C3AED))
                        )
                    )
                    .clickable {
                        if (hasMicPermission) {
                            liveCaption = ""
                            matchedReferenceTitle = ""
                            statusText = "Listening... Speak clearly"
                            controller.startActiveCommandWindow(timeoutMs = 12_000L)
                        } else {
                            permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        }
                    }
                    .testTag("neli_voice_mic_orb"),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (isListeningNow) Icons.Default.GraphicEq else Icons.Default.Mic,
                    contentDescription = "Neli Microphone",
                    tint = Color.White,
                    modifier = Modifier.size(38.dp)
                )
            }

            // Live Speech Caption Box
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color(0xFF060811))
                    .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(16.dp))
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = if (liveCaption.isNotBlank()) "\"$liveCaption\"" else statusText,
                    color = if (liveCaption.isNotBlank()) Color.White else Color(0xFF94A3B8),
                    fontSize = 15.sp,
                    fontWeight = if (liveCaption.isNotBlank()) FontWeight.Bold else FontWeight.Medium,
                    textAlign = TextAlign.Center,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (matchedReferenceTitle.isNotBlank()) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(NeliGenreCyan.copy(alpha = 0.16f))
                        .border(1.dp, NeliGenreCyan.copy(alpha = 0.6f), RoundedCornerShape(12.dp))
                        .padding(horizontal = 14.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "Matched: $matchedReferenceTitle",
                        color = NeliGenreCyan,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Text(
                text = "Noise-Cancelling • Far-Field • Swahili & 10+ Languages (${regionInfo.countryCode.ifBlank { "GLOBAL" }})",
                color = Color(0xFF64748B),
                fontSize = 11.sp,
                textAlign = TextAlign.Center
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (canUseSystemVoiceIntent) {
                    Button(
                        onClick = { launchSystemVoiceDialog() },
                        colors = ButtonDefaults.buttonColors(containerColor = NeliMagenta),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .tvButtonGrow(shape = RoundedCornerShape(14.dp), onClick = { launchSystemVoiceDialog() })
                            .testTag("neli_voice_system_mic_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Mic,
                            contentDescription = "System Mic",
                            tint = Color.White,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "TV / System Mic",
                            color = Color.White,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1
                        )
                    }
                }
                Button(
                    onClick = onDismiss,
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF1E2438)),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .focusRequester(closeFocusRequester)
                        .tvButtonGrow(shape = RoundedCornerShape(14.dp), onClick = onDismiss)
                        .testTag("neli_voice_popup_close_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Close",
                        tint = Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Close",
                        color = Color.White,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

/**
 * Sleek Google TV-style bottom live-caption bar shown when "Hey Neli" wakes hands-free inside the app.
 */
@Composable
fun NeliInAppVoiceCaptionBar(
    visible: Boolean,
    captionText: String,
    matchedTitle: String = "",
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(180)) + slideInVertically { it / 2 },
        exit = fadeOut(tween(180)) + slideOutVertically { it / 2 },
        modifier = modifier
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 40.dp, vertical = 28.dp),
            contentAlignment = Alignment.BottomCenter
        ) {
            Row(
                modifier = Modifier
                    .widthIn(min = 280.dp, max = 680.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .background(Color(0xEE080A12))
                    .border(
                        width = 2.dp,
                        brush = Brush.horizontalGradient(GeminiFocusGradientColors),
                        shape = RoundedCornerShape(24.dp)
                    )
                    .padding(horizontal = 24.dp, vertical = 14.dp)
                    .testTag("neli_hands_free_caption_bar"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(Brush.linearGradient(listOf(NeliMagenta, NeliGenreCyan))),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.GraphicEq,
                        contentDescription = "Neli Listening",
                        tint = Color.White,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f, fill = false)) {
                    Text(
                        text = captionText.ifBlank { "Listening... Say a movie or command" },
                        color = Color.White,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (matchedTitle.isNotBlank()) {
                        Text(
                            text = matchedTitle,
                            color = NeliGenreCyan,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}
