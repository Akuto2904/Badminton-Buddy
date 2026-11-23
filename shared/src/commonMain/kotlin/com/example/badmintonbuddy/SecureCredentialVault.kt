package com.example.badmintonbuddy

/**
 * Platform-protected storage for the local authentication record.
 * Android encrypts the value with an Android Keystore key; iOS stores it in Keychain.
 */
expect object SecureCredentialVault {
    fun read(): String?
    fun write(value: String?)
}
