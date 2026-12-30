package com.example.badmintonbuddy

/** A plan's reminder as the phone's scheduler needs it, also after a restart. */
data class PlanReminder(
    /** 0 = Monday. */
    val weekdays: Set<Int>,
    /** Minutes after midnight, local time. */
    val minuteOfDay: Int,
    /** The next session, such as "Week 2 · Session 1 of 3: Attack". */
    val text: String,
    /** The local day of the latest session: one that is already done needs no reminder. */
    val lastSessionDay: Long? = null
)

/** Which days a plan falls on. A missed day changes nothing: the next session waits for the next chosen day. */
object PlanSchedule {
    fun weekday(epochDay: Long): Int = (epochDay - LocalDays.mondayOf(epochDay)).toInt()

    /** The first chosen day from [today] on that hasn't had a session yet, or null without any chosen day. */
    fun nextDay(today: Long, weekdays: Set<Int>, lastSessionDay: Long?): Long? =
        (today..today + 7).firstOrNull { weekday(it) in weekdays && (lastSessionDay == null || it > lastSessionDay) }

    /** The next reminder after [nowMillis]. Clock changes keep the chosen local time. */
    fun nextReminderMillis(nowMillis: Long, reminder: PlanReminder, tz: UtcOffsetAt): Long? {
        var day = LocalDays.epochDay(nowMillis, tz)
        repeat(3) {
            day = nextDay(day, reminder.weekdays, reminder.lastSessionDay) ?: return null
            val at = atLocalTime(day, reminder.minuteOfDay, tz)
            if (at > nowMillis) return at
            day++
        }
        return null
    }

    /** The instant of a local time of day. One that the clocks skip in spring becomes the time an hour later. */
    fun atLocalTime(epochDay: Long, minuteOfDay: Int, tz: UtcOffsetAt): Long {
        val local = epochDay * LocalDays.DAY_MILLIS + minuteOfDay * 60_000L
        val before = tz.offsetMillis(local - LocalDays.DAY_MILLIS)
        val guess = local - before
        val offset = tz.offsetMillis(guess)
        if (offset == before) return guess
        val adjusted = local - offset
        // In the skipped hour neither offset fits; the one from before the change moves it forward.
        return if (tz.offsetMillis(adjusted) == offset) adjusted else guess
    }

    fun encodeWeekdays(weekdays: Set<Int>): String = weekdays.sorted().joinToString(",")

    fun decodeWeekdays(text: String): Set<Int> = text.split(',').mapNotNull { it.trim().toIntOrNull() }.filter { it in 0..6 }.toSet()
}
