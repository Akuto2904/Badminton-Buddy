package com.example.badmintonbuddy

/**
 * Builds that had accounts kept an encrypted record of every account's email and PBKDF2 password
 * verifier on the device. Nothing reads it any more, so it is erased on startup after an upgrade.
 * Safe to call on every launch: it does nothing once the record is gone.
 */
internal expect fun removeLegacyAccountRecord()
