package com.example.badmintonbuddy

import com.russhwolf.settings.ExperimentalSettingsImplementation
import com.russhwolf.settings.KeychainSettings

/** Deletes the old account record from the Keychain. */
@OptIn(ExperimentalSettingsImplementation::class)
internal actual fun removeLegacyAccountRecord() {
    runCatching { KeychainSettings("com.example.badmintonbuddy.local-auth").clear() }
}
