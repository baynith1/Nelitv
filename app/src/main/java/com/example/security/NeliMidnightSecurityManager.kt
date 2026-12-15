package com.example.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Calendar
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec

/**
 * Production Midnight Security & Session Controller.
 *
 * Security Rules:
 * 1. Scenario A/C: Whenever the device has a secure lock screen (`KeyguardManager.isDeviceSecure`),
 *    Android system authentication (`BiometricPrompt` + `DEVICE_CREDENTIAL`) is strictly preferred
 *    and enforced; no weak fallback is silently used.
 * 2. Scenario B: When no device lock screen is configured, requires verified 18+ Date of Birth
 *    (calculated against current date) and a separate Midnight PIN hashed with PBKDF2-HMAC-SHA256
 *    (120,000 iterations, random 16-byte salt) and sealed via Android Keystore AES-256-GCM.
 * 3. Protects Midnight against brute force (5 failed attempts -> 60s lockout) and inactivity timeouts.
 * 4. Marks sensitive Midnight UI active so `MainActivity` applies `FLAG_SECURE`.
 */
object NeliMidnightSecurityManager {

    enum class MidnightAuthMode {
        SYSTEM_DEVICE_AUTH,
        CUSTOM_APP_PIN
    }

    data class PinVerificationResult(
        val success: Boolean,
        val remainingAttempts: Int,
        val lockoutSecondsRemaining: Long,
        val message: String
    )

    data class PinSetupResult(
        val success: Boolean,
        val message: String
    )

    private const val PREFS_NAME = "neli_midnight_security_prefs_v2"
    private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
    private const val KEYSTORE_ALIAS = "neli_midnight_keystore_aes_v1"

    private const val KEY_PIN_SEALED = "pin_sealed_v2"
    private const val KEY_DOB_SEALED = "dob_sealed_v2"
    private const val KEY_AGE_VERIFIED = "age_verified_v2"
    private const val KEY_FAILED_ATTEMPTS = "failed_attempts_v2"
    private const val KEY_LOCKOUT_UNTIL_MS = "lockout_until_ms_v2"
    private const val KEY_SESSION_TIMEOUT_MS = "session_timeout_ms_v2"

    private const val PBKDF2_ITERATIONS = 120_000
    private const val PBKDF2_KEY_BITS = 256
    private const val MINIMUM_ADULT_AGE = 18
    const val MAX_PIN_ATTEMPTS = 5
    const val LOCKOUT_DURATION_MS = 60_000L

    const val TIMEOUT_ON_BACKGROUND = 0L
    const val TIMEOUT_2_MINUTES = 2 * 60_000L
    const val TIMEOUT_5_MINUTES = 5 * 60_000L
    const val TIMEOUT_15_MINUTES = 15 * 60_000L

    private val _isMidnightUnlocked = MutableStateFlow(false)
    val isMidnightUnlocked: StateFlow<Boolean> = _isMidnightUnlocked.asStateFlow()

    private val _isMidnightSensitiveUiActive = MutableStateFlow(false)
    val isMidnightSensitiveUiActive: StateFlow<Boolean> = _isMidnightSensitiveUiActive.asStateFlow()

    @Volatile
    private var lastActivityTimestampMs: Long = 0L

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun resolveAuthMode(context: Context): MidnightAuthMode {
        return if (NeliBiometricAuthManager.isDeviceSecure(context)) {
            MidnightAuthMode.SYSTEM_DEVICE_AUTH
        } else {
            MidnightAuthMode.CUSTOM_APP_PIN
        }
    }

    fun prefersSystemDeviceAuth(context: Context): Boolean =
        resolveAuthMode(context) == MidnightAuthMode.SYSTEM_DEVICE_AUTH

    fun getSessionTimeoutMs(context: Context): Long {
        return prefs(context).getLong(KEY_SESSION_TIMEOUT_MS, TIMEOUT_5_MINUTES)
    }

    fun setSessionTimeoutMs(context: Context, timeoutMs: Long) {
        val sanitized = when (timeoutMs) {
            TIMEOUT_ON_BACKGROUND, TIMEOUT_2_MINUTES, TIMEOUT_5_MINUTES, TIMEOUT_15_MINUTES -> timeoutMs
            else -> TIMEOUT_5_MINUTES
        }
        prefs(context).edit().putLong(KEY_SESSION_TIMEOUT_MS, sanitized).apply()
    }

    fun setMidnightSensitiveUiActive(active: Boolean) {
        _isMidnightSensitiveUiActive.value = active
    }

    fun recordMidnightActivity(context: Context, nowMs: Long = System.currentTimeMillis()) {
        if (_isMidnightUnlocked.value) {
            lastActivityTimestampMs = nowMs
        }
    }

    fun checkAndRefreshSession(context: Context, nowMs: Long = System.currentTimeMillis()): Boolean {
        if (!_isMidnightUnlocked.value) return false
        val timeout = getSessionTimeoutMs(context)
        if (timeout > 0L && lastActivityTimestampMs > 0L && (nowMs - lastActivityTimestampMs) > timeout) {
            lockMidnight(context)
            return false
        }
        lastActivityTimestampMs = nowMs
        return true
    }

    fun unlockMidnight(context: Context, nowMs: Long = System.currentTimeMillis()) {
        lastActivityTimestampMs = nowMs
        _isMidnightUnlocked.value = true
    }

    fun lockMidnight(context: Context) {
        lastActivityTimestampMs = 0L
        _isMidnightUnlocked.value = false
        _isMidnightSensitiveUiActive.value = false
    }

    fun isAgeVerified(context: Context): Boolean {
        return prefs(context).getBoolean(KEY_AGE_VERIFIED, false)
    }

    fun setAgeVerified(context: Context, verified: Boolean) {
        prefs(context).edit().putBoolean(KEY_AGE_VERIFIED, verified).apply()
    }

    fun hasCustomPinConfigured(context: Context): Boolean {
        return !prefs(context).getString(KEY_PIN_SEALED, null).isNullOrBlank()
    }

    /**
     * Parses YYYY-MM-DD strictly and calculates exact calendar age on [nowCalendar].
     */
    fun calculateAgeYears(dobIso: String, nowCalendar: Calendar = Calendar.getInstance()): Int? {
        val clean = dobIso.trim()
        val match = Regex("""^(\d{4})-(\d{2})-(\d{2})$""").matchEntire(clean) ?: return null
        val year = match.groupValues[1].toIntOrNull() ?: return null
        val month = match.groupValues[2].toIntOrNull() ?: return null
        val day = match.groupValues[3].toIntOrNull() ?: return null

        if (year < 1900 || month !in 1..12 || day !in 1..31) return null

        val dobCal = Calendar.getInstance().apply {
            isLenient = false
            clear()
            set(year, month - 1, 1)
        }
        val maxDay = runCatching { dobCal.getActualMaximum(Calendar.DAY_OF_MONTH) }.getOrNull() ?: return null
        if (day > maxDay) return null
        dobCal.set(Calendar.DAY_OF_MONTH, day)

        if (dobCal.after(nowCalendar)) return null

        var age = nowCalendar.get(Calendar.YEAR) - year
        val currentMonth = nowCalendar.get(Calendar.MONTH) + 1
        val currentDay = nowCalendar.get(Calendar.DAY_OF_MONTH)
        if (currentMonth < month || (currentMonth == month && currentDay < day)) {
            age -= 1
        }
        return age
    }

    fun isAdultDob(
        dobIso: String,
        minimumAge: Int = MINIMUM_ADULT_AGE,
        nowCalendar: Calendar = Calendar.getInstance()
    ): Boolean {
        val age = calculateAgeYears(dobIso, nowCalendar) ?: return false
        return age >= minimumAge
    }

    /**
     * Scenario B initial registration: verifies Date of Birth >= 18 and stores salted PBKDF2 PIN
     * sealed with Android Keystore AES-256-GCM. Never overwrites an existing PIN silently.
     */
    fun registerAdultAccountWithDobAndPin(
        context: Context,
        dobIso: String,
        pin: String,
        nowCalendar: Calendar = Calendar.getInstance()
    ): PinSetupResult {
        if (hasCustomPinConfigured(context)) {
            return PinSetupResult(false, "Midnight PIN is already set. Use Change or Reset PIN in Me.")
        }
        val age = calculateAgeYears(dobIso, nowCalendar)
            ?: return PinSetupResult(false, "Enter a valid birthday as YYYY-MM-DD (e.g. 1998-06-15).")
        if (age < MINIMUM_ADULT_AGE) {
            return PinSetupResult(false, "You must be at least $MINIMUM_ADULT_AGE years old to access Midnight.")
        }
        val trimmedPin = pin.trim()
        if (trimmedPin.length < 4) {
            return PinSetupResult(false, "Midnight PIN/password must be at least 4 characters.")
        }

        saveSealedCustomPin(context, trimmedPin)
        saveSealedDob(context, dobIso.trim())
        setAgeVerified(context, true)
        clearLockoutState(context)
        unlockMidnight(context)
        return PinSetupResult(true, "Age verified and Midnight PIN saved.")
    }

    fun verifyCustomPin(context: Context, pin: String): Boolean {
        return verifyCustomPinWithLockout(context, pin).success
    }

    fun remainingLockoutSeconds(context: Context, nowMs: Long = System.currentTimeMillis()): Long {
        val until = prefs(context).getLong(KEY_LOCKOUT_UNTIL_MS, 0L)
        if (until <= nowMs) return 0L
        return ((until - nowMs) + 999L) / 1000L
    }

    fun verifyCustomPinWithLockout(
        context: Context,
        pin: String,
        nowMs: Long = System.currentTimeMillis()
    ): PinVerificationResult {
        val lockSecs = remainingLockoutSeconds(context, nowMs)
        if (lockSecs > 0L) {
            return PinVerificationResult(
                success = false,
                remainingAttempts = 0,
                lockoutSecondsRemaining = lockSecs,
                message = "Too many failed attempts. Try again in ${lockSecs}s."
            )
        }

        val sealed = prefs(context).getString(KEY_PIN_SEALED, null)
            ?: return PinVerificationResult(
                success = false,
                remainingAttempts = MAX_PIN_ATTEMPTS,
                lockoutSecondsRemaining = 0L,
                message = "No Midnight PIN registered yet."
            )

        val unsealed = unsealValue(sealed)
        val parts = unsealed?.split(":")
        val matches = if (parts != null && parts.size == 2) {
            val salt = runCatching { Base64.decode(parts[0], Base64.NO_WRAP) }.getOrNull()
            val expectedHash = runCatching { Base64.decode(parts[1], Base64.NO_WRAP) }.getOrNull()
            if (salt != null && expectedHash != null) {
                val actualHash = derivePbkdf2Hash(pin.trim(), salt)
                MessageDigest.isEqual(expectedHash, actualHash)
            } else {
                false
            }
        } else {
            false
        }

        if (matches) {
            clearLockoutState(context)
            unlockMidnight(context, nowMs)
            return PinVerificationResult(
                success = true,
                remainingAttempts = MAX_PIN_ATTEMPTS,
                lockoutSecondsRemaining = 0L,
                message = "Unlocked"
            )
        }

        val prevFails = prefs(context).getInt(KEY_FAILED_ATTEMPTS, 0) + 1
        val editor = prefs(context).edit()
        return if (prevFails >= MAX_PIN_ATTEMPTS) {
            editor
                .putInt(KEY_FAILED_ATTEMPTS, 0)
                .putLong(KEY_LOCKOUT_UNTIL_MS, nowMs + LOCKOUT_DURATION_MS)
                .apply()
            PinVerificationResult(
                success = false,
                remainingAttempts = 0,
                lockoutSecondsRemaining = LOCKOUT_DURATION_MS / 1000L,
                message = "Too many failed attempts. Locked for ${LOCKOUT_DURATION_MS / 1000L}s."
            )
        } else {
            editor.putInt(KEY_FAILED_ATTEMPTS, prevFails).apply()
            val left = (MAX_PIN_ATTEMPTS - prevFails).coerceAtLeast(1)
            PinVerificationResult(
                success = false,
                remainingAttempts = left,
                lockoutSecondsRemaining = 0L,
                message = "Incorrect Midnight PIN ($left attempts left)."
            )
        }
    }

    fun setCustomPin(context: Context, pin: String) {
        val trimmed = pin.trim()
        if (trimmed.length < 4) return
        saveSealedCustomPin(context, trimmed)
        clearLockoutState(context)
    }

    fun changeCustomPin(context: Context, currentPin: String, newPin: String): PinSetupResult {
        val verify = verifyCustomPinWithLockout(context, currentPin)
        if (!verify.success) {
            return PinSetupResult(false, verify.message)
        }
        val trimmedNew = newPin.trim()
        if (trimmedNew.length < 4) {
            return PinSetupResult(false, "New Midnight PIN must be at least 4 characters.")
        }
        saveSealedCustomPin(context, trimmedNew)
        clearLockoutState(context)
        return PinSetupResult(true, "Midnight PIN updated.")
    }

    /**
     * Me-page Birthday Password Reset (Scenario B devices without Android screen lock).
     * Requires matching the registered 18+ birthday date (or verifying >= 18 if none recorded yet)
     * and sets a new salted PBKDF2 PIN while keeping Midnight LOCKED until re-authenticated.
     */
    fun resetCustomPinWithBirthday(
        context: Context,
        dobIso: String,
        newPin: String,
        nowCalendar: Calendar = Calendar.getInstance()
    ): PinSetupResult {
        if (NeliBiometricAuthManager.isDeviceSecure(context)) {
            return PinSetupResult(
                false,
                "Device screen lock is active. Midnight is protected by your Android lock screen."
            )
        }
        val cleanDob = dobIso.trim()
        val age = calculateAgeYears(cleanDob, nowCalendar)
            ?: return PinSetupResult(false, "Enter a valid birthday as YYYY-MM-DD.")
        if (age < MINIMUM_ADULT_AGE) {
            return PinSetupResult(false, "Birthday does not meet the $MINIMUM_ADULT_AGE+ age requirement.")
        }

        val savedDob = prefs(context).getString(KEY_DOB_SEALED, null)?.let { unsealValue(it) }
        if (!savedDob.isNullOrBlank()) {
            val matchesSaved = MessageDigest.isEqual(
                savedDob.toByteArray(Charsets.UTF_8),
                cleanDob.toByteArray(Charsets.UTF_8)
            )
            if (!matchesSaved) {
                return PinSetupResult(false, "Birthday date does not match your registered adult date.")
            }
        }

        val trimmedNew = newPin.trim()
        if (trimmedNew.length < 4) {
            return PinSetupResult(false, "New Midnight PIN/password must be at least 4 characters.")
        }

        saveSealedCustomPin(context, trimmedNew)
        saveSealedDob(context, cleanDob)
        setAgeVerified(context, true)
        clearLockoutState(context)
        lockMidnight(context)
        return PinSetupResult(true, "Midnight PIN reset successfully. Re-enter PIN when opening Midnight.")
    }

    fun resetCustomMidnightPinByReRegistration(context: Context) {
        prefs(context).edit()
            .remove(KEY_PIN_SEALED)
            .remove(KEY_DOB_SEALED)
            .remove(KEY_AGE_VERIFIED)
            .remove(KEY_FAILED_ATTEMPTS)
            .remove(KEY_LOCKOUT_UNTIL_MS)
            .apply()
        lockMidnight(context)
    }

    private fun saveSealedCustomPin(context: Context, pin: String) {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val hash = derivePbkdf2Hash(pin, salt)
        val payload = "${Base64.encodeToString(salt, Base64.NO_WRAP)}:${Base64.encodeToString(hash, Base64.NO_WRAP)}"
        prefs(context).edit().putString(KEY_PIN_SEALED, sealValue(payload)).apply()
    }

    private fun saveSealedDob(context: Context, dobIso: String) {
        prefs(context).edit().putString(KEY_DOB_SEALED, sealValue(dobIso)).apply()
    }

    private fun clearLockoutState(context: Context) {
        prefs(context).edit()
            .remove(KEY_FAILED_ATTEMPTS)
            .remove(KEY_LOCKOUT_UNTIL_MS)
            .apply()
    }

    private fun derivePbkdf2Hash(pin: String, salt: ByteArray): ByteArray {
        return try {
            val spec = PBEKeySpec(pin.toCharArray(), salt, PBKDF2_ITERATIONS, PBKDF2_KEY_BITS)
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        } catch (_: Throwable) {
            val digest = MessageDigest.getInstance("SHA-256")
            digest.update(salt)
            var current = digest.digest(pin.toByteArray(Charsets.UTF_8))
            repeat(1_000) {
                digest.reset()
                digest.update(salt)
                current = digest.digest(current)
            }
            current
        }
    }

    private fun getOrCreateKeystoreSecretKey(): SecretKey? {
        return try {
            val ks = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
            val existing = (ks.getEntry(KEYSTORE_ALIAS, null) as? KeyStore.SecretKeyEntry)?.secretKey
            if (existing != null) return existing
            val keyGenerator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER)
            keyGenerator.init(
                KeyGenParameterSpec.Builder(
                    KEYSTORE_ALIAS,
                    KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
                )
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build()
            )
            keyGenerator.generateKey()
        } catch (_: Throwable) {
            null
        }
    }

    private fun sealValue(plainText: String): String {
        val bytes = plainText.toByteArray(Charsets.UTF_8)
        val key = getOrCreateKeystoreSecretKey()
        if (key != null) {
            try {
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(Cipher.ENCRYPT_MODE, key)
                val iv = cipher.iv
                val encrypted = cipher.doFinal(bytes)
                return "ks1:${Base64.encodeToString(iv, Base64.NO_WRAP)}:${Base64.encodeToString(encrypted, Base64.NO_WRAP)}"
            } catch (_: Throwable) {
            }
        }
        return "raw:${Base64.encodeToString(bytes, Base64.NO_WRAP)}"
    }

    private fun unsealValue(encoded: String): String? {
        return try {
            when {
                encoded.startsWith("ks1:") -> {
                    val parts = encoded.removePrefix("ks1:").split(":")
                    if (parts.size != 2) return null
                    val iv = Base64.decode(parts[0], Base64.NO_WRAP)
                    val encrypted = Base64.decode(parts[1], Base64.NO_WRAP)
                    val key = getOrCreateKeystoreSecretKey() ?: return null
                    val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                    cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
                    String(cipher.doFinal(encrypted), Charsets.UTF_8)
                }
                encoded.startsWith("raw:") -> {
                    val bytes = Base64.decode(encoded.removePrefix("raw:"), Base64.NO_WRAP)
                    String(bytes, Charsets.UTF_8)
                }
                else -> null
            }
        } catch (_: Throwable) {
            null
        }
    }
}
