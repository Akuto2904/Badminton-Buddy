package com.example.badmintonbuddy

import com.russhwolf.settings.ExperimentalSettingsImplementation
import com.russhwolf.settings.KeychainSettings

@OptIn(ExperimentalSettingsImplementation::class)
actual object SecureCredentialVault {
    private const val RECORD_KEY = "encrypted_local_auth_record"
    private val keychain = KeychainSettings("com.example.badmintonbuddy.local-auth")

    actual fun read(): String? = keychain.getStringOrNull(RECORD_KEY)

    actual fun write(value: String?) {
        if (value == null) {
            keychain.remove(RECORD_KEY)
        } else {
            keychain.putString(RECORD_KEY, value)
        }
    }
}
