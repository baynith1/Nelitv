package com.example.ai

/**
 * Central feature flag controlling all Neli AI surfaces (Mobile, Tablet, Smart TV,
 * Account card, floating overlay, and background voice services).
 *
 * Set [IS_AI_ENABLED] to `false` to hide every AI feature cleanly without deleting code,
 * and flip back to `true` whenever you want to re-enable Neli AI.
 */
object NeliAiFeatureFlags {
    const val IS_AI_ENABLED: Boolean = false
}
