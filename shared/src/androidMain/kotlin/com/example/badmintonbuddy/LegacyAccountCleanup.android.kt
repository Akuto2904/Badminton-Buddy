package com.example.badmintonbuddy

import java.security.KeyStore

/** Deletes the old account vault (private SharedPreferences file) and its Android Keystore key. */
internal actual fun removeLegacyAccountRecord() {
    AndroidAppContext.applicationContext?.let { context ->
        runCatching { context.deleteSharedPreferences(LEGACY_PREFERENCES) }
    }
    runCatching {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        if (keyStore.containsAlias(LEGACY_KEY_ALIAS)) keyStore.deleteEntry(LEGACY_KEY_ALIAS)
    }
}

private const val LEGACY_PREFERENCES = "badminton_buddy_secure_auth"
private const val LEGACY_KEY_ALIAS = "badminton_buddy_local_auth_key"
