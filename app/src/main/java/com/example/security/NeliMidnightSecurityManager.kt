package com.example.security

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Manages Midnight session unlock state.
 * Rule: Unlocked once per app session (remains unlocked while navigating inside the app,
 * re-locks only upon a fresh app launch/cold start from outside the app).
 */
object NeliMidnightSecurityManager {

    private val _isMidnightUnlocked = MutableStateFlow(false)
    val isMidnightUnlocked: StateFlow<Boolean> = _isMidnightUnlocked.asStateFlow()

    fun checkAndRefreshSession(context: Context) {
        // Keeps session unlocked as long as the user stays inside the app session.
    }

    fun unlockMidnight(context: Context) {
        _isMidnightUnlocked.value = true
    }

    fun lockMidnight(context: Context) {
        _isMidnightUnlocked.value = false
    }

    fun isAgeVerified(context: Context): Boolean {
        val prefs = context.applicationContext.getSharedPreferences("neli_midnight_security_prefs_v1", Context.MODE_PRIVATE)
        return prefs.getBoolean("age_verified", false)
    }

    fun setAgeVerified(context: Context, verified: Boolean) {
        context.applicationContext.getSharedPreferences("neli_midnight_security_prefs_v1", Context.MODE_PRIVATE)
            .edit().putBoolean("age_verified", verified).apply()
    }

    fun setCustomPin(context: Context, pin: String) {
        val hashed = pin.hashCode().toString()
        context.applicationContext.getSharedPreferences("neli_midnight_security_prefs_v1", Context.MODE_PRIVATE)
            .edit().putString("custom_pin_hash", hashed).apply()
    }

    fun verifyCustomPin(context: Context, pin: String): Boolean {
        val prefs = context.applicationContext.getSharedPreferences("neli_midnight_security_prefs_v1", Context.MODE_PRIVATE)
        val saved = prefs.getString("custom_pin_hash", null) ?: return false
        return saved == pin.hashCode().toString()
    }
}
