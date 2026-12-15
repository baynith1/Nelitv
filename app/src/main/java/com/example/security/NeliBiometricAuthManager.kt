package com.example.security

import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import android.os.Build
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import java.util.UUID
import java.util.concurrent.Executor

/**
 * Official Android Native Biometric & Device Credential Security Manager
 * for NeliPlay Midnight Protected Content.
 *
 * Strictly delegates verification to Android's official system authentication layers:
 * - BiometricPrompt API
 * - BiometricManager (BIOMETRIC_STRONG | BIOMETRIC_WEAK | DEVICE_CREDENTIAL)
 * - KeyguardManager (isDeviceSecure & API < 30 ConfirmDeviceCredentialIntent fallback)
 *
 * Never collects, reads, or stores the user's Android PIN, pattern, password, fingerprint, or face.
 */
object NeliBiometricAuthManager {

    interface BiometricCallback {
        fun onAuthenticationSuccess()
        fun onAuthenticationError(errorCode: Int, errString: String)
        fun onAuthenticationFailed()
    }

    @Volatile
    var isPromptInProgress: Boolean = false
        private set

    /**
     * Checks Android Keyguard directly to know if a device lock screen (PIN, Pattern, Password)
     * is currently configured on the device.
     */
    fun isDeviceSecure(context: Context): Boolean {
        return try {
            val km = context.applicationContext.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
            km?.isDeviceSecure == true
        } catch (_: Throwable) {
            false
        }
    }

    fun hasBiometricEnrolled(context: Context): Boolean {
        return try {
            val biometricManager = BiometricManager.from(context)
            val result = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                biometricManager.canAuthenticate(
                    BiometricManager.Authenticators.BIOMETRIC_STRONG or
                        BiometricManager.Authenticators.BIOMETRIC_WEAK
                )
            } else {
                @Suppress("DEPRECATION")
                biometricManager.canAuthenticate()
            }
            result == BiometricManager.BIOMETRIC_SUCCESS
        } catch (_: Throwable) {
            false
        }
    }

    fun canAuthenticate(context: Context): Int {
        return try {
            val biometricManager = BiometricManager.from(context)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                biometricManager.canAuthenticate(
                    BiometricManager.Authenticators.BIOMETRIC_STRONG or
                        BiometricManager.Authenticators.BIOMETRIC_WEAK or
                        BiometricManager.Authenticators.DEVICE_CREDENTIAL
                )
            } else {
                if (hasBiometricEnrolled(context) || isDeviceSecure(context)) {
                    BiometricManager.BIOMETRIC_SUCCESS
                } else {
                    @Suppress("DEPRECATION")
                    biometricManager.canAuthenticate()
                }
            }
        } catch (_: Throwable) {
            if (isDeviceSecure(context)) BiometricManager.BIOMETRIC_SUCCESS
            else BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE
        }
    }

    fun isBiometricAvailable(context: Context): Boolean {
        return canAuthenticate(context) == BiometricManager.BIOMETRIC_SUCCESS
    }

    fun authenticate(
        activity: FragmentActivity,
        title: String = "NeliPlay Midnight Security",
        subtitle: String = "Verify with fingerprint, face, or your device lock screen",
        @Suppress("UNUSED_PARAMETER") negativeButtonText: String = "Cancel",
        callback: BiometricCallback
    ) {
        if (activity.isFinishing || activity.isDestroyed) {
            callback.onAuthenticationError(-1, "Screen is no longer active.")
            return
        }
        if (!isDeviceSecure(activity) && !hasBiometricEnrolled(activity)) {
            callback.onAuthenticationError(-2, "No Android screen lock or biometric is enrolled.")
            return
        }

        val executor: Executor = ContextCompat.getMainExecutor(activity)
        isPromptInProgress = true

        // If on API < 30 and no biometrics are enrolled (only PIN/Pattern/Password), use Keyguard ConfirmCredential
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R && !hasBiometricEnrolled(activity) && isDeviceSecure(activity)) {
            launchLegacyKeyguardCredential(activity, title, subtitle, callback)
            return
        }

        val biometricPrompt = BiometricPrompt(
            activity,
            executor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    super.onAuthenticationSucceeded(result)
                    isPromptInProgress = false
                    callback.onAuthenticationSuccess()
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    super.onAuthenticationError(errorCode, errString)
                    isPromptInProgress = false
                    callback.onAuthenticationError(errorCode, errString.toString())
                }

                override fun onAuthenticationFailed() {
                    super.onAuthenticationFailed()
                    // Prompt stays active for retries until system lockout or user cancels.
                    callback.onAuthenticationFailed()
                }
            }
        )

        val promptInfoBuilder = BiometricPrompt.PromptInfo.Builder()
            .setTitle(title)
            .setSubtitle(subtitle)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            promptInfoBuilder.setAllowedAuthenticators(
                BiometricManager.Authenticators.BIOMETRIC_STRONG or
                    BiometricManager.Authenticators.BIOMETRIC_WEAK or
                    BiometricManager.Authenticators.DEVICE_CREDENTIAL
            )
        } else {
            @Suppress("DEPRECATION")
            promptInfoBuilder.setDeviceCredentialAllowed(true)
        }

        try {
            promptInfoBuilder.setConfirmationRequired(true)
        } catch (_: Throwable) {
        }

        try {
            biometricPrompt.authenticate(promptInfoBuilder.build())
        } catch (e: Throwable) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R && isDeviceSecure(activity)) {
                launchLegacyKeyguardCredential(activity, title, subtitle, callback)
            } else {
                isPromptInProgress = false
                callback.onAuthenticationError(-1, e.localizedMessage ?: "Authentication initialization failed")
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun launchLegacyKeyguardCredential(
        activity: FragmentActivity,
        title: String,
        subtitle: String,
        callback: BiometricCallback
    ) {
        try {
            val km = activity.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
            val intent = km?.createConfirmDeviceCredentialIntent(title, subtitle)
            if (intent == null) {
                isPromptInProgress = false
                callback.onAuthenticationError(-3, "Device lock screen credential prompt unavailable.")
                return
            }
            var launcher: ActivityResultLauncher<android.content.Intent>? = null
            val key = "neli_midnight_keyguard_${UUID.randomUUID()}"
            launcher = activity.activityResultRegistry.register(
                key,
                ActivityResultContracts.StartActivityForResult()
            ) { result ->
                isPromptInProgress = false
                runCatching { launcher?.unregister() }
                if (result.resultCode == Activity.RESULT_OK) {
                    callback.onAuthenticationSuccess()
                } else {
                    callback.onAuthenticationError(
                        BiometricPrompt.ERROR_USER_CANCELED,
                        "Device authentication cancelled."
                    )
                }
            }
            launcher.launch(intent)
        } catch (e: Throwable) {
            isPromptInProgress = false
            callback.onAuthenticationError(-1, e.localizedMessage ?: "Device credential prompt failed.")
        }
    }
}
