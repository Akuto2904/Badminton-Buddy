package com.example.badmintonbuddy

import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity

/**
 * AndroidX BiometricPrompt (Class 3 / strong biometrics only). Needs MainActivity to be a
 * FragmentActivity. Returns UNAVAILABLE on host tests or when no activity is attached.
 */
actual object BiometricAuthenticator {
    actual fun availability(): BiometricAvailability {
        val context = AndroidAppContext.applicationContext ?: return BiometricAvailability.UNAVAILABLE
        return runCatching {
            when (BiometricManager.from(context).canAuthenticate(BIOMETRIC_STRONG)) {
                BiometricManager.BIOMETRIC_SUCCESS -> BiometricAvailability.AVAILABLE
                BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED -> BiometricAvailability.NOT_ENROLLED
                BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE -> BiometricAvailability.NO_HARDWARE
                else -> BiometricAvailability.UNAVAILABLE
            }
        }.getOrDefault(BiometricAvailability.UNAVAILABLE)
    }

    actual fun authenticate(title: String, subtitle: String, onResult: (BiometricResult) -> Unit) {
        val activity = AndroidAppContext.activity as? FragmentActivity
        if (activity == null || availability() != BiometricAvailability.AVAILABLE) {
            onResult(BiometricResult.Failed("Biometric sign-in isn't available right now. Use your password."))
            return
        }
        val callback = object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                onResult(BiometricResult.Success)
            }

            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                val cancelled = errorCode == BiometricPrompt.ERROR_USER_CANCELED ||
                    errorCode == BiometricPrompt.ERROR_NEGATIVE_BUTTON ||
                    errorCode == BiometricPrompt.ERROR_CANCELED
                onResult(if (cancelled) BiometricResult.Cancelled else BiometricResult.Failed("$errString. Use your password."))
            }
            // onAuthenticationFailed (unrecognised finger/face) is left to the prompt, which lets the user retry.
        }
        val promptInfo = BiometricPrompt.PromptInfo.Builder()
            .setTitle(title)
            .setSubtitle(subtitle)
            .setNegativeButtonText("Use password")
            .setAllowedAuthenticators(BIOMETRIC_STRONG)
            .build()
        runCatching {
            BiometricPrompt(activity, ContextCompat.getMainExecutor(activity), callback).authenticate(promptInfo)
        }.onFailure { onResult(BiometricResult.Failed("Couldn't start biometric sign-in. Use your password.")) }
    }
}
