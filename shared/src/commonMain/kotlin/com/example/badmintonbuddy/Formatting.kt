package com.example.badmintonbuddy

import kotlin.math.abs
import kotlin.math.round

/**
 * Formats a duration in seconds as "M:SS" (e.g. 120 -> "2:00"). Negative values clamp to "0:00".
 * Shared by drill timers, warm-up timers and rest prompts.
 */
internal fun formatDuration(seconds: Int): String {
    val s = seconds.coerceAtLeast(0)
    return "${s / 60}:${(s % 60).toString().padStart(2, '0')}"
}

/**
 * A number of tenths as text with one decimal: 24 -> "2.4", -3 -> "-0.3". The decimal point is always
 * ".", whatever the phone's language. Callers round to tenths themselves, because figures, spoken text
 * and the CSV export round differently.
 */
internal fun formatTenths(tenths: Long): String {
    val size = abs(tenths)
    return "${if (tenths < 0) "-" else ""}${size / 10}.${size % 10}"
}

internal fun formatTenths(tenths: Int): String = formatTenths(tenths.toLong())

/** "1.2", "2.0": one decimal, rounded (stored values can be 1.2000000476837158). */
internal fun formatIntervalSeconds(seconds: Double): String = formatTenths(round(seconds * 10).toLong())

/** "1 match", "4 matches". [many] is only needed when adding "s" isn't enough. */
internal fun counted(count: Number, one: String, many: String = "${one}s"): String =
    "$count ${if (count.toLong() == 1L) one else many}"
