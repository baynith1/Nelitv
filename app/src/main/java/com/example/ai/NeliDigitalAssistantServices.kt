package com.example.ai

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.service.voice.VoiceInteractionService
import android.service.voice.VoiceInteractionSession
import android.service.voice.VoiceInteractionSessionService
import android.speech.RecognitionService
import android.speech.SpeechRecognizer
import com.example.MainActivity

/**
 * System Digital Assistant entry services that route Android Voice/Assist triggers
 * directly into [MainActivity] to open the GLOBAL LINK-powered Neli AI assistant.
 */
class NeliVoiceInteractionService : VoiceInteractionService()

class NeliVoiceInteractionSessionService : VoiceInteractionSessionService() {
    override fun onNewSession(args: Bundle?): VoiceInteractionSession {
        return NeliVoiceInteractionSession(this)
    }
}

class NeliVoiceInteractionSession(context: Context) : VoiceInteractionSession(context) {
    override fun onShow(args: Bundle?, showFlags: Int) {
        super.onShow(args, showFlags)
        NeliDigitalAssistantHelper.wakeNeliAiFromSystemTrigger(context)
        hide()
    }
}

class NeliRecognitionService : RecognitionService() {
    override fun onStartListening(recognizerIntent: Intent?, listener: Callback?) {
        NeliDigitalAssistantHelper.wakeNeliAiFromSystemTrigger(applicationContext)
        runCatching {
            listener?.readyForSpeech(Bundle())
            listener?.endOfSpeech()
            listener?.error(SpeechRecognizer.ERROR_NO_MATCH)
        }
    }

    override fun onCancel(listener: Callback?) = Unit

    override fun onStopListening(listener: Callback?) {
        runCatching { listener?.endOfSpeech() }
    }
}

object NeliDigitalAssistantHelper {
    fun isNeliDefaultDigitalAssistant(context: Context): Boolean {
        return runCatching {
            val assistant = Settings.Secure.getString(context.contentResolver, "assistant").orEmpty()
            val voiceService = Settings.Secure.getString(context.contentResolver, "voice_interaction_service").orEmpty()
            val pkg = context.packageName
            assistant.contains(pkg, ignoreCase = true) || voiceService.contains(pkg, ignoreCase = true)
        }.getOrDefault(false)
    }

    fun wakeNeliAiFromSystemTrigger(context: Context) {
        wakeScreenBriefly(context)
        runCatching {
            val launch = Intent(context, MainActivity::class.java).apply {
                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP
                )
                putExtra(NeliAiAssistActivity.EXTRA_START_NELI_AI_VOICE, true)
            }
            context.startActivity(launch)
        }
    }

    @Suppress("DEPRECATION")
    private fun wakeScreenBriefly(context: Context) {
        runCatching {
            val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return
            if (!pm.isInteractive) {
                val wl = pm.newWakeLock(
                    PowerManager.SCREEN_BRIGHT_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP,
                    "NeliPlay:NeliAiWake"
                )
                wl.acquire(4_000L)
            }
        }
    }
}
