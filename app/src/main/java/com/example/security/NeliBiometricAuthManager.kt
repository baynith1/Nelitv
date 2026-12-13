package com.example.security

import android.content.Context
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import java.util.concurrent.Executor

/**
 * Official Android Native Biometric & Device Credential Security Manager
 * for NeliPlay Midnight Protected Content.
 *
 * Utilizes:
 * - BiometricPrompt API
 * - BiometricManager (BIOMETRIC_STRONG | DEVICE_CREDENTIAL)
 * - Fingerprint, Face, and Device PIN/Pattern/Password fallback.
 */
object NeliBiometricAuthManager {

    interface BiometricCallback {
        fun onAuthenticationSuccess()
        fun onAuthenticationError(errorCode: Int, errString: String)
        fun onAuthenticationFailed()
    }

    fun canAuthenticate(context: Context): Int {
        val biometricManager = BiometricManager.from(context)
        return biometricManager.canAuthenticate(
            BiometricManager.Authenticators.BIOMETRIC_STRONG or
                BiometricManager.Authenticators.BIOMETRIC_WEAK or
                BiometricManager.Authenticators.DEVICE_CREDENTIAL
        )
    }

    fun isBiometricAvailable(context: Context): Boolean {
        val result = canAuthenticate(context)
        return result == BiometricManager.BIOMETRIC_SUCCESS
    }

    fun authenticate(
        activity: FragmentActivity,
        title: String = "NeliPlay Midnight Security",
        subtitle: String = "Authenticate to access mature entertainment",
        negativeButtonText: String = "Cancel",
        callback: BiometricCallback
    ) {
        val executor: Executor = ContextCompat.getMainExecutor(activity)

        val biometricPrompt = BiometricPrompt(
            activity,
            executor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    super.onAuthenticationSucceeded(result)
                    callback.onAuthenticationSuccess()
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    super.onAuthenticationError(errorCode, errString)
                    callback.onAuthenticationError(errorCode, errString.toString())
                }

                override fun onAuthenticationFailed() {
                    super.onAuthenticationFailed()
                    callback.onAuthenticationFailed()
                }
            }
        )

        val promptInfoBuilder = BiometricPrompt.PromptInfo.Builder()
            .setTitle(title)
            .setSubtitle(subtitle)
            .setAllowedAuthenticators(
                BiometricManager.Authenticators.BIOMETRIC_STRONG or
                    BiometricManager.Authenticators.BIOMETRIC_WEAK or
                    BiometricManager.Authenticators.DEVICE_CREDENTIAL
            )

        // If DEVICE_CREDENTIAL is used alongside biometric, negative button cannot be set simultaneously in older Android versions.
        // We set confirmation required or fallback cleanly.
        try {
            promptInfoBuilder.setConfirmationRequired(true)
        } catch (_: Throwable) {
        }

        val promptInfo = promptInfoBuilder.build()

        try {
            biometricPrompt.authenticate(promptInfo)
        } catch (e: Throwable) {
            callback.onAuthenticationError(-1, e.localizedMessage ?: "Authentication initialization failed")
        }
    }
}
