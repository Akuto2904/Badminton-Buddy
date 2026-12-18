package com.example.badmintonbuddy

/**
 * Logs a recoverable problem (a failed save, a sound that couldn't load). Android sends it to logcat
 * as a warning; iOS prints it. Never pass personal data: messages may be read with adb on a user's phone.
 */
internal expect fun logWarning(tag: String, message: String)
