package com.example.badmintonbuddy

import kotlin.random.Random

/** The device's current UTC offset in milliseconds (includes daylight saving). */
expect fun localUtcOffsetMillis(): Long

/** The device time zone's UTC offset in force at [utcMillis] (so past dates use their own daylight saving). */
expect fun localUtcOffsetMillisAt(utcMillis: Long): Long

/** Today's recommendation on the Home dashboard. */
enum class DailyTraining(val title: String, val subtitle: String, val action: String) {
    FOOTWORK("Footwork fundamentals", "Shadow movement • Set your own pace", "Start a footwork drill"),
    MATCH("Play a match", "Track every rally with the built-in scoreboard", "Open the scoreboard"),
    TECHNIQUE("Watch technique videos", "Serves, movement, positioning & shot selection", "Browse technique videos");

    companion object {
        /** Days since 1970-01-01 in local time, so the pick changes at local midnight. */
        fun localEpochDay(nowMillis: Long, utcOffsetMillis: Long): Long =
            (nowMillis + utcOffsetMillis).floorDiv(86_400_000L)

        /** Deterministic for a given day: the same pick all day, varying day to day. */
        fun forEpochDay(epochDay: Long): DailyTraining = entries[Random(epochDay).nextInt(entries.size)]

        fun today(): DailyTraining = forEpochDay(localEpochDay(currentTimeMillis(), localUtcOffsetMillis()))
    }
}
