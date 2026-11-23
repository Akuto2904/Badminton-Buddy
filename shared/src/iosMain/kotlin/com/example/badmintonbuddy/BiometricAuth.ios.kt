package com.example.badmintonbuddy

/** iOS stub: Face ID / Touch ID are not wired up, so the biometric option stays hidden. */
actual object BiometricAuthenticator {
    actual fun availability(): BiometricAvailability = BiometricAvailability.UNAVAILABLE

    actual fun authenticate(title: String, subtitle: String, onResult: (BiometricResult) -> Unit) {
        onResult(BiometricResult.Failed("Biometric sign-in isn't available on this device."))
    }
}
