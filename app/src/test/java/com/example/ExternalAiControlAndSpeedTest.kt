package com.example

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import com.example.voice.NeliAndroidVoiceIntentAdapter
import com.example.voice.NeliAppSection
import com.example.voice.NeliVoiceAction
import com.example.voice.NeliVoiceCommand
import com.example.voice.NeliVoiceCommandRouter
import com.example.voice.NeliVoiceNavigationEvent
import com.example.voice.NeliVoiceSource
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class ExternalAiControlAndSpeedTest {

    @Before
    fun setUp() {
        NeliVoiceCommandRouter.resetForTesting()
    }

    @Test
    fun globalLinkAndNeliAiAreCompletelyRemoved() {
        val removedClasses = listOf(
            "com.example.globallink.GlobalLinkApiClient",
            "com.example.globallink.GlobalLinkModels",
            "com.example.globallink.DeviceCommunicationService",
            "com.example.ai.NeliAiGlobalHost",
            "com.example.ai.NeliAiGlobalLinkController",
            "com.example.ai.NeliAiFeatureFlags",
            "com.example.ai.NeliAiAssistActivity",
            "com.example.ai.NeliVoiceInteractionService"
        )
        removedClasses.forEach { className ->
            val exists = runCatching { Class.forName(className) }.isSuccess
            assertFalse("Obsolete class must be removed: $className", exists)
        }
    }

    @Test
    fun allExternalAiAssistantsParseWakeWordsAndControlNeliPlayIncludingSignIn() {
        val bixbySignIn = NeliAndroidVoiceIntentAdapter.parseNaturalLanguageCommand(
            "Hi Bixby, sign in with Google on NeliPlay"
        )
        assertNotNull(bixbySignIn)
        assertEquals(NeliVoiceAction.SIGN_IN_GOOGLE, bixbySignIn?.action)
        assertEquals(NeliVoiceSource.SAMSUNG_BIXBY, bixbySignIn?.source)

        val geminiSignIn = NeliAndroidVoiceIntentAdapter.parseNaturalLanguageCommand(
            "Hey Gemini, log in to NeliPlay"
        )
        assertNotNull(geminiSignIn)
        assertEquals(NeliVoiceAction.SIGN_IN, geminiSignIn?.action)
        assertEquals(NeliVoiceSource.GEMINI, geminiSignIn?.source)

        val googleAssistantSwahiliSignIn = NeliAndroidVoiceIntentAdapter.parseNaturalLanguageCommand(
            "Hey Google, ingia kwa Google kwenye NeliPlay"
        )
        assertNotNull(googleAssistantSwahiliSignIn)
        assertEquals(NeliVoiceAction.SIGN_IN_GOOGLE, googleAssistantSwahiliSignIn?.action)
        assertEquals(NeliVoiceSource.GOOGLE_ASSISTANT, googleAssistantSwahiliSignIn?.source)

        val siriSignUp = NeliAndroidVoiceIntentAdapter.parseNaturalLanguageCommand(
            "Hey Siri, create account on NeliPlay"
        )
        assertNotNull(siriSignUp)
        assertEquals(NeliVoiceAction.SIGN_UP, siriSignUp?.action)
        assertEquals(NeliVoiceSource.APPLE_SIRI, siriSignUp?.source)

        val alexaLiveTv = NeliAndroidVoiceIntentAdapter.parseNaturalLanguageCommand(
            "Hey Alexa, open Live TV on NeliPlay"
        )
        assertNotNull(alexaLiveTv)
        assertEquals(NeliVoiceAction.OPEN_LIVE_TV, alexaLiveTv?.action)
        assertEquals(NeliVoiceSource.AMAZON_ALEXA, alexaLiveTv?.source)

        val chatGptPremium = NeliAndroidVoiceIntentAdapter.parseNaturalLanguageCommand(
            "ChatGPT, open premium on NeliPlay"
        )
        assertNotNull(chatGptPremium)
        assertEquals(NeliVoiceAction.OPEN_PREMIUM, chatGptPremium?.action)
        assertEquals(NeliVoiceSource.CHATGPT, chatGptPremium?.source)

        val claudeDownload = NeliAndroidVoiceIntentAdapter.parseNaturalLanguageCommand(
            "Claude, download Spider-Man on NeliPlay"
        )
        assertNotNull(claudeDownload)
        assertEquals(NeliVoiceAction.DOWNLOAD_CONTENT, claudeDownload?.action)
        assertEquals("Spider-Man", claudeDownload?.query)
        assertEquals(NeliVoiceSource.CLAUDE, claudeDownload?.source)

        val copilotSignOut = NeliAndroidVoiceIntentAdapter.parseNaturalLanguageCommand(
            "Hey Copilot, sign out on NeliPlay"
        )
        assertNotNull(copilotSignOut)
        assertEquals(NeliVoiceAction.SIGN_OUT, copilotSignOut?.action)
        assertEquals(NeliVoiceSource.COPILOT, copilotSignOut?.source)

        val perplexityBack = NeliAndroidVoiceIntentAdapter.parseNaturalLanguageCommand(
            "Perplexity, go back"
        )
        assertNotNull(perplexityBack)
        assertEquals(NeliVoiceAction.GO_BACK, perplexityBack?.action)
        assertEquals(NeliVoiceSource.PERPLEXITY, perplexityBack?.source)
    }

    @Test
    fun bixbyIntentsDirectActionsAndDeepLinksTranslateCleanly() {
        val bixbyIntent = Intent(NeliAndroidVoiceIntentAdapter.ACTION_BIXBY_ACTION).apply {
            putExtra("bixby_action", "SIGN_IN_GOOGLE")
        }
        val bixbyCmd = NeliAndroidVoiceIntentAdapter.translateIntent(bixbyIntent)
        assertNotNull(bixbyCmd)
        assertEquals(NeliVoiceAction.SIGN_IN_GOOGLE, bixbyCmd?.action)
        assertEquals(NeliVoiceSource.SAMSUNG_BIXBY, bixbyCmd?.source)

        val directArgs = Bundle().apply {
            putString("provider", "gemini")
            putString("query", "Azam Sport 1")
        }
        val directCmd = NeliAndroidVoiceIntentAdapter.translateDirectAction("play_content", directArgs)
        assertNotNull(directCmd)
        assertEquals(NeliVoiceAction.PLAY_CONTENT, directCmd?.action)
        assertEquals("Azam Sport 1", directCmd?.query)
        assertEquals(NeliVoiceSource.GEMINI, directCmd?.source)

        val siriDeepLink = NeliAndroidVoiceIntentAdapter.translateDeepLinkUri(
            "neliplay://siri/sign_in_google"
        )
        assertNotNull(siriDeepLink)
        assertEquals(NeliVoiceAction.SIGN_IN_GOOGLE, siriDeepLink?.action)
        assertEquals(NeliVoiceSource.APPLE_SIRI, siriDeepLink?.source)

        val claudeDeepLink = NeliAndroidVoiceIntentAdapter.translateDeepLinkUri(
            "neliplay://claude?q=open%20premium"
        )
        assertNotNull(claudeDeepLink)
        assertEquals(NeliVoiceAction.OPEN_PREMIUM, claudeDeepLink?.action)
        assertEquals(NeliVoiceSource.CLAUDE, claudeDeepLink?.source)

        val googleSignInUri = NeliAndroidVoiceIntentAdapter.translateDeepLinkUri("neliplay://google-signin")
        assertEquals(NeliVoiceAction.SIGN_IN_GOOGLE, googleSignInUri?.action)
        assertEquals(NeliAppSection.SIGN_IN, googleSignInUri?.section)

        val backUri = NeliAndroidVoiceIntentAdapter.translateDeepLinkUri("neliplay://back")
        assertEquals(NeliVoiceAction.GO_BACK, backUri?.action)

        // Ensure seek-back still maps to SEEK_BACKWARD while plain "go back" maps to GO_BACK
        val seekBackCmd = NeliAndroidVoiceIntentAdapter.parseNaturalLanguageCommand("go back 30 seconds")
        assertEquals(NeliVoiceAction.SEEK_BACKWARD, seekBackCmd?.action)
        assertEquals(30_000L, seekBackCmd?.seekDeltaMs)
    }

    @Test
    fun securityGuardsBlockUnsafeTargetsAndStripRawPasswords() {
        val unsafeAdmin = NeliVoiceCommand(
            action = NeliVoiceAction.OPEN_CONTENT,
            contentId = "admin_secret_panel"
        ).validatedOrNull()
        assertNull(unsafeAdmin)

        val unsafeJs = NeliVoiceCommand(
            action = NeliVoiceAction.SEARCH_CONTENT,
            query = "javascript:alert(1)"
        ).validatedOrNull()
        assertNull(unsafeJs)

        val withPasswordMeta = NeliVoiceCommand(
            action = NeliVoiceAction.SIGN_IN,
            query = "user@example.com",
            metadata = mapOf("password" to "SuperSecret123", "provider" to "bixby")
        ).validatedOrNull()
        assertNotNull(withPasswordMeta)
        assertFalse(withPasswordMeta!!.metadata.containsKey("password"))
        assertEquals("bixby", withPasswordMeta.metadata["provider"])
    }

    @Test
    fun routerEmitsSignInSignOutPremiumAndBackNavigationEvents() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        val received = mutableListOf<NeliVoiceNavigationEvent>()
        val job = launch(start = kotlinx.coroutines.CoroutineStart.UNDISPATCHED) {
            NeliVoiceCommandRouter.events.collect { received.add(it) }
        }
        NeliVoiceCommandRouter.setUiCollectorActive(true)

        assertTrue(
            NeliVoiceCommandRouter.routeCommand(
                context,
                NeliVoiceCommand(action = NeliVoiceAction.SIGN_IN_GOOGLE, source = NeliVoiceSource.SAMSUNG_BIXBY),
                isTvDevice = false
            )
        )
        assertTrue(
            NeliVoiceCommandRouter.routeCommand(
                context,
                NeliVoiceCommand(action = NeliVoiceAction.OPEN_PREMIUM, source = NeliVoiceSource.CHATGPT),
                isTvDevice = false
            )
        )
        assertTrue(
            NeliVoiceCommandRouter.routeCommand(
                context,
                NeliVoiceCommand(action = NeliVoiceAction.GO_BACK, source = NeliVoiceSource.CLAUDE),
                isTvDevice = false
            )
        )
        assertTrue(
            NeliVoiceCommandRouter.routeCommand(
                context,
                NeliVoiceCommand(action = NeliVoiceAction.SIGN_OUT, source = NeliVoiceSource.GEMINI),
                isTvDevice = false
            )
        )

        // Allow collector coroutine to process buffered emissions
        kotlinx.coroutines.yield()
        kotlinx.coroutines.delay(50L)
        job.cancel()

        assertTrue(received.any { it is NeliVoiceNavigationEvent.RequestSignIn && it.preferGoogle })
        assertTrue(received.any { it is NeliVoiceNavigationEvent.OpenPremium })
        assertTrue(received.any { it is NeliVoiceNavigationEvent.NavigateBack })
        assertTrue(received.any { it is NeliVoiceNavigationEvent.RequestSignOut })
    }
}
