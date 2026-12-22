package com.example.ui.tv

import android.view.KeyEvent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.ChannelRepository
import com.example.model.LiveChannel
import com.example.ui.theme.NeliLogoGradientBrush
import com.example.ui.theme.NeliMagenta
import com.example.ui.theme.NeliNeonCyan
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Smart TV Remote Numbered Channel Control (1–999):
 * - Press 1 -> shows "CH 1 • Azam One", waits 3 seconds, then automatically starts Azam One.
 * - Supports single (1), double (19), and triple-digit (102) channel numbers; each new digit resets the 3s timer.
 * - Pressing OK / Enter while the number badge is open tunes immediately; Back cancels.
 */
object NeliTvRemoteNumberController {

    const val AUTO_TUNE_DELAY_MS: Long = 3_000L
    const val MAX_DIGITS: Int = 3

    data class NumberEntryState(
        val digits: String = "",
        val inputVersion: Long = 0L,
        val commitNowTick: Long = 0L,
        val notFoundMessage: String? = null
    ) {
        val isActive: Boolean
            get() = digits.isNotEmpty() || !notFoundMessage.isNullOrBlank()

        val parsedChannelNumber: Int?
            get() = digits.toIntOrNull()?.takeIf { it > 0 }
    }

    private val _state = MutableStateFlow(NumberEntryState())
    val state: StateFlow<NumberEntryState> = _state.asStateFlow()

    @Volatile
    var isSearchInputActive: Boolean = false

    fun keyCodeToDigit(keyCode: Int): Int? = when (keyCode) {
        KeyEvent.KEYCODE_0, KeyEvent.KEYCODE_NUMPAD_0 -> 0
        KeyEvent.KEYCODE_1, KeyEvent.KEYCODE_NUMPAD_1 -> 1
        KeyEvent.KEYCODE_2, KeyEvent.KEYCODE_NUMPAD_2 -> 2
        KeyEvent.KEYCODE_3, KeyEvent.KEYCODE_NUMPAD_3 -> 3
        KeyEvent.KEYCODE_4, KeyEvent.KEYCODE_NUMPAD_4 -> 4
        KeyEvent.KEYCODE_5, KeyEvent.KEYCODE_NUMPAD_5 -> 5
        KeyEvent.KEYCODE_6, KeyEvent.KEYCODE_NUMPAD_6 -> 6
        KeyEvent.KEYCODE_7, KeyEvent.KEYCODE_NUMPAD_7 -> 7
        KeyEvent.KEYCODE_8, KeyEvent.KEYCODE_NUMPAD_8 -> 8
        KeyEvent.KEYCODE_9, KeyEvent.KEYCODE_NUMPAD_9 -> 9
        else -> null
    }

    fun onDigitPressed(digit: Int) {
        if (digit !in 0..9) return
        val current = _state.value
        val base = if (current.notFoundMessage != null) "" else current.digits
        if (base.isEmpty() && digit == 0) {
            return
        }
        val nextDigits = if (base.length >= MAX_DIGITS) {
            digit.toString()
        } else {
            base + digit.toString()
        }
        _state.value = NumberEntryState(
            digits = nextDigits,
            inputVersion = current.inputVersion + 1L,
            commitNowTick = current.commitNowTick,
            notFoundMessage = null
        )
    }

    fun commitNowIfActive(): Boolean {
        val current = _state.value
        if (current.digits.isEmpty()) return false
        _state.value = current.copy(commitNowTick = current.commitNowTick + 1L)
        return true
    }

    fun cancelIfActive(): Boolean {
        val current = _state.value
        if (!current.isActive) return false
        clear()
        return true
    }

    fun showNotFound(message: String) {
        val current = _state.value
        _state.value = NumberEntryState(
            digits = "",
            inputVersion = current.inputVersion + 1L,
            commitNowTick = current.commitNowTick,
            notFoundMessage = message
        )
    }

    fun clear() {
        val current = _state.value
        _state.value = NumberEntryState(
            digits = "",
            inputVersion = current.inputVersion + 1L,
            commitNowTick = current.commitNowTick,
            notFoundMessage = null
        )
    }

    /**
     * Resolves a 1-based TV channel number against the prioritized channel list
     * (1 = Azam One, 2 = Azam Two, 3 = Sinema Zetu, ... up to 3-digit channel numbers).
     */
    fun resolveChannelByNumber(
        channels: List<LiveChannel>,
        channelNumber: Int
    ): LiveChannel? {
        if (channelNumber <= 0) return null
        val ordered = ChannelRepository.getPrioritizedAllChannels(channels)
        return ordered.getOrNull(channelNumber - 1)
    }
}

/**
 * Floating Smart TV OSD channel-number badge rendered on top of both HomeScreen and PlayerScreen.
 * Automatically tunes to the entered channel after 3 seconds (or immediately when OK/Enter is pressed).
 */
@Composable
fun NeliTvNumberEntryOverlay(
    liveChannels: List<LiveChannel>,
    onTuneChannel: (LiveChannel) -> Unit,
    modifier: Modifier = Modifier
) {
    val entryState by NeliTvRemoteNumberController.state.collectAsState()
    val orderedChannels = remember(liveChannels) {
        ChannelRepository.getPrioritizedAllChannels(liveChannels)
    }

    val enteredNumber = entryState.parsedChannelNumber
    val matchedChannel = remember(enteredNumber, orderedChannels) {
        if (enteredNumber != null) orderedChannels.getOrNull(enteredNumber - 1) else null
    }

    var remainingFraction by remember { mutableFloatStateOf(1f) }

    // 3-second auto-tune countdown that resets cleanly on every new digit
    LaunchedEffect(entryState.digits, entryState.inputVersion) {
        val num = entryState.parsedChannelNumber
        if (num == null) {
            if (!entryState.notFoundMessage.isNullOrBlank()) {
                delay(2_000L)
                NeliTvRemoteNumberController.clear()
            }
            return@LaunchedEffect
        }
        val totalMs = NeliTvRemoteNumberController.AUTO_TUNE_DELAY_MS
        val stepMs = 50L
        var elapsed = 0L
        remainingFraction = 1f
        while (elapsed < totalMs) {
            delay(stepMs)
            elapsed += stepMs
            remainingFraction = ((totalMs - elapsed).toFloat() / totalMs.toFloat()).coerceIn(0f, 1f)
        }
        val target = NeliTvRemoteNumberController.resolveChannelByNumber(orderedChannels, num)
        if (target != null) {
            NeliTvRemoteNumberController.clear()
            onTuneChannel(target)
        } else {
            NeliTvRemoteNumberController.showNotFound("Chaneli #$num haipo (1–${orderedChannels.size})")
        }
    }

    // Immediate commit when TV user presses OK / Enter while typing a channel number
    LaunchedEffect(entryState.commitNowTick) {
        if (entryState.commitNowTick <= 0L) return@LaunchedEffect
        val num = entryState.parsedChannelNumber ?: return@LaunchedEffect
        val target = NeliTvRemoteNumberController.resolveChannelByNumber(orderedChannels, num)
        if (target != null) {
            NeliTvRemoteNumberController.clear()
            onTuneChannel(target)
        } else {
            NeliTvRemoteNumberController.showNotFound("Chaneli #$num haipo (1–${orderedChannels.size})")
        }
    }

    AnimatedVisibility(
        visible = entryState.isActive,
        enter = fadeIn() + scaleIn(initialScale = 0.92f),
        exit = fadeOut() + scaleOut(targetScale = 0.94f),
        modifier = modifier
            .padding(top = 26.dp, end = 30.dp)
            .testTag("tv_remote_number_osd")
    ) {
        val digitsText = entryState.digits
        val notFound = entryState.notFoundMessage
        Column(
            modifier = Modifier
                .widthIn(min = 240.dp, max = 360.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(Color(0xEE080910))
                .border(2.dp, NeliLogoGradientBrush, RoundedCornerShape(18.dp))
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (!notFound.isNullOrBlank()) {
                Text(
                    text = notFound,
                    color = Color(0xFFFFB4B4),
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2
                )
            } else {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(42.dp)
                            .clip(CircleShape)
                            .background(NeliLogoGradientBrush),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.LiveTv,
                            contentDescription = "TV Channel Number",
                            tint = Color.White,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Column {
                        Text(
                            text = "CH $digitsText",
                            color = Color.White,
                            fontSize = 34.sp,
                            lineHeight = 36.sp,
                            fontWeight = FontWeight.Black,
                            letterSpacing = 1.5.sp,
                            modifier = Modifier.testTag("tv_remote_number_value")
                        )
                        Text(
                            text = matchedChannel?.name ?: "Chaneli #$digitsText haipo (1–${orderedChannels.size})",
                            color = if (matchedChannel != null) NeliNeonCyan else Color(0xFFFFB4B4),
                            fontSize = 15.sp,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Spacer(modifier = Modifier.height(2.dp))

                LinearProgressIndicator(
                    progress = { remainingFraction },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                        .clip(CircleShape),
                    color = if (matchedChannel != null) NeliMagenta else Color(0xFFFF6B6B),
                    trackColor = Color(0x33FFFFFF)
                )

                val secondsLeft = ((remainingFraction * 3f).toInt() + 1).coerceIn(1, 3)
                Text(
                    text = if (matchedChannel != null) {
                        "Inaanza baada ya ${secondsLeft}s • Bonyeza OK kucheza sasa"
                    } else {
                        "Weka namba 1–${orderedChannels.size}"
                    },
                    color = Color(0xFFD4D4D8),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
