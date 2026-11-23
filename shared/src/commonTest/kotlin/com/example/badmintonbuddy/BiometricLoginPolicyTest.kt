package com.example.badmintonbuddy

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class BiometricLoginPolicyTest {
    private val available = BiometricAvailability.AVAILABLE

    @Test
    fun signInButtonOnlyForExistingOptedInAccountOnCapableDevice() {
        assertTrue(BiometricLoginPolicy.showSignInButton(hasAccount = true, biometricEnabled = true, availability = available, creatingAccount = false))
        // No account yet: biometrics can never replace account creation.
        assertFalse(BiometricLoginPolicy.showSignInButton(hasAccount = false, biometricEnabled = true, availability = available, creatingAccount = false))
        // Not opted in, or on the Create Account form.
        assertFalse(BiometricLoginPolicy.showSignInButton(hasAccount = true, biometricEnabled = false, availability = available, creatingAccount = false))
        assertFalse(BiometricLoginPolicy.showSignInButton(hasAccount = true, biometricEnabled = true, availability = available, creatingAccount = true))
        // Unsupported or un-enrolled hardware hides it, leaving password sign-in.
        listOf(BiometricAvailability.NOT_ENROLLED, BiometricAvailability.NO_HARDWARE, BiometricAvailability.UNAVAILABLE).forEach {
            assertFalse(BiometricLoginPolicy.showSignInButton(hasAccount = true, biometricEnabled = true, availability = it, creatingAccount = false))
        }
    }

    @Test
    fun enablingRequiresSignedInUserAndEnrolledHardware() {
        assertTrue(BiometricLoginPolicy.canEnable(signedIn = true, availability = available))
        assertFalse(BiometricLoginPolicy.canEnable(signedIn = false, availability = available))
        assertFalse(BiometricLoginPolicy.canEnable(signedIn = true, availability = BiometricAvailability.NOT_ENROLLED))
        assertFalse(BiometricLoginPolicy.canEnable(signedIn = true, availability = BiometricAvailability.NO_HARDWARE))
    }

    @Test
    fun settingsTextExplainsStateAndKeepsPasswordFallback() {
        assertTrue(BiometricLoginPolicy.settingsDescription(available, enabled = true).contains("password still works"))
        assertTrue(BiometricLoginPolicy.settingsDescription(available, enabled = false).contains("password still works"))
        assertTrue(BiometricLoginPolicy.settingsDescription(BiometricAvailability.NOT_ENROLLED, enabled = false).contains("device settings"))
        assertEquals(
            4,
            BiometricAvailability.entries.map { BiometricLoginPolicy.settingsDescription(it, enabled = false) }.distinct().size
        )
    }
}
