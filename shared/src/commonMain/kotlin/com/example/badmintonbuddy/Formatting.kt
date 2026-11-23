package com.example.badmintonbuddy

/**
 * Formats a duration in seconds as "M:SS" (e.g. 120 -> "2:00"). Negative values clamp to "0:00".
 * Shared by drill timers, warm-up timers and clip playback.
 */
internal fun formatDuration(seconds: Int): String {
    val s = seconds.coerceAtLeast(0)
    return "${s / 60}:${(s % 60).toString().padStart(2, '0')}"
}
