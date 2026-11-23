package com.example.badmintonbuddy

/**
 * Platform abstraction for Kotlin Multiplatform.
 *
 * Each target (Android, iOS) provides an actual implementation
 * that reports the platform name and OS version.
 */
interface Platform {
    /** Human-readable platform identifier (e.g. "Android 34"). */
    val name: String
}

/** Returns the [Platform] implementation for the current target. */
expect fun getPlatform(): Platform
