package com.example.badmintonbuddy

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Platform-protected storage for the local authentication record on Android.
 *
 * The record is encrypted with AES-256-GCM using a non-exportable key held in the Android Keystore,
 * and stored in private SharedPreferences. Keystore keys are device-bound and are not included in
 * backups, so the app sets `android:allowBackup="false"`; the record does not survive reinstall.
 *
 * Records written by older builds (hardcoded-key AES-CBC) are decrypted once and re-encrypted
 * with the Keystore key on first read.
 */
actual object SecureCredentialVault {
    private const val PREFERENCES = "badminton_buddy_secure_auth"
    private const val VALUE_KEY = "keystore_auth_record"
    private const val LEGACY_VALUE_KEY = "persistent_auth_record"
    private const val LEGACY_OLDEST_KEY = "encrypted_record"
    private const val KEYSTORE = "AndroidKeyStore"
    private const val KEY_ALIAS = "badminton_buddy_local_auth_key"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val GCM_IV_LENGTH = 12
    private const val GCM_TAG_BITS = 128

    actual fun read(): String? {
        val context = AndroidAppContext.applicationContext ?: return null
        val preferences = context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)

        preferences.getString(VALUE_KEY, null)?.let { encoded ->
            return runCatching {
                val combined = Base64.decode(encoded, Base64.NO_WRAP)
                require(combined.size > GCM_IV_LENGTH)
                val cipher = Cipher.getInstance(TRANSFORMATION)
                cipher.init(
                    Cipher.DECRYPT_MODE,
                    getOrCreateKey(),
                    GCMParameterSpec(GCM_TAG_BITS, combined.copyOfRange(0, GCM_IV_LENGTH)),
                )
                cipher.doFinal(combined.copyOfRange(GCM_IV_LENGTH, combined.size)).decodeToString()
            }.getOrNull()
        }

        val legacy = preferences.getString(LEGACY_VALUE_KEY, null)
            ?: preferences.getString(LEGACY_OLDEST_KEY, null)
            ?: return null
        val migrated = decryptLegacy(legacy) ?: return null
        runCatching { write(migrated) }
        return migrated
    }

    actual fun write(value: String?) {
        val context = checkNotNull(AndroidAppContext.applicationContext) {
            "Android secure storage is unavailable before the app is initialized."
        }
        val preferences = context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
        val editor = preferences.edit().remove(LEGACY_VALUE_KEY).remove(LEGACY_OLDEST_KEY)
        if (value == null) {
            check(editor.remove(VALUE_KEY).commit()) {
                "Unable to clear the local authentication record."
            }
            return
        }

        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val packed = cipher.iv + cipher.doFinal(value.encodeToByteArray())

        check(editor.putString(VALUE_KEY, Base64.encodeToString(packed, Base64.NO_WRAP)).commit()) {
            "Unable to save the encrypted local authentication record."
        }
    }

    private fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        (keyStore.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        return generator.generateKey()
    }

    /** Reads records from older builds that used a hardcoded PBKDF2-derived AES-CBC key. Migration only. */
    private fun decryptLegacy(encoded: String): String? = runCatching {
        val combined = Base64.decode(encoded, Base64.NO_WRAP)
        require(combined.size > 16)
        val salt = "BadmintonBuddy25".encodeToByteArray()
        val spec = PBEKeySpec("BadmintonBuddySecretVault2025!".toCharArray(), salt, 10_000, 256)
        val rawKey = try {
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
        val key = SecretKeySpec(rawKey, "AES")
        rawKey.fill(0)
        val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
        cipher.init(Cipher.DECRYPT_MODE, key, IvParameterSpec(combined.copyOfRange(0, 16)))
        cipher.doFinal(combined.copyOfRange(16, combined.size)).decodeToString()
    }.getOrNull()
}
