package com.example.badmintonbuddy

/** Whether this device can do strong biometric authentication right now. */
enum class BiometricAvailability { AVAILABLE, NOT_ENROLLED, NO_HARDWARE, UNAVAILABLE }

sealed interface BiometricResult {
    data object Success : BiometricResult
    /** The user cancelled or chose "Use password"; not an error. */
    data object Cancelled : BiometricResult
    data class Failed(val message: String) : BiometricResult
}

/** Platform biometric prompt. Android uses AndroidX BiometricPrompt; iOS reports [BiometricAvailability.UNAVAILABLE]. */
expect object BiometricAuthenticator {
    fun availability(): BiometricAvailability
    fun authenticate(title: String, subtitle: String, onResult: (BiometricResult) -> Unit)
}

/**
 * Pure rules for when biometric sign-in is offered. Password sign-in is never removed by these
 * rules; biometrics are only an extra shortcut for an existing account that opted in.
 */
object BiometricLoginPolicy {
    /** Show "Sign in with Biometrics" on the sign-in screen (never on Create Account). */
    fun showSignInButton(
        hasAccount: Boolean,
        biometricEnabled: Boolean,
        availability: BiometricAvailability,
        creatingAccount: Boolean
    ): Boolean = hasAccount && biometricEnabled && !creatingAccount && availability == BiometricAvailability.AVAILABLE

    /** The Settings toggle can be switched on only by a signed-in user on a capable, enrolled device. */
    fun canEnable(signedIn: Boolean, availability: BiometricAvailability): Boolean =
        signedIn && availability == BiometricAvailability.AVAILABLE

    /** Helper text under the Settings toggle. */
    fun settingsDescription(availability: BiometricAvailability, enabled: Boolean): String = when (availability) {
        BiometricAvailability.AVAILABLE ->
            if (enabled) "Fingerprint or face unlock can sign you in. Your password still works."
            else "Turn on to sign in with fingerprint or face unlock. Your password still works."
        BiometricAvailability.NOT_ENROLLED -> "Set up a fingerprint or face unlock in your device settings to use this."
        BiometricAvailability.NO_HARDWARE -> "This device has no supported fingerprint or face sensor."
        BiometricAvailability.UNAVAILABLE -> "Biometric sign-in isn't available on this device right now."
    }
}
