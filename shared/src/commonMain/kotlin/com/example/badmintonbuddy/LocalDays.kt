package com.example.badmintonbuddy

/** The device's current UTC offset in milliseconds (includes daylight saving). */
expect fun localUtcOffsetMillis(): Long

/** The device time zone's UTC offset in force at [utcMillis] (so past dates use their own daylight saving). */
expect fun localUtcOffsetMillisAt(utcMillis: Long): Long

/** Date and time of [utcMillis] for lists and details, in the phone's own time zone and format. */
expect fun formatDateTime(utcMillis: Long): String

/**
 * The local UTC offset in force at a given instant. Taking the instant (rather than one fixed offset)
 * keeps sessions on the right local day and week across daylight-saving changes.
 */
fun interface UtcOffsetAt {
    fun offsetMillis(utcMillis: Long): Long

    companion object {
        fun fixed(offsetMillis: Long) = UtcOffsetAt { offsetMillis }

        /** The device's time zone, including its past and future clock changes. */
        val device: UtcOffsetAt = UtcOffsetAt { localUtcOffsetMillisAt(it) }
    }
}

/** A calendar date; [month] is 1 to 12. */
data class CivilDate(val year: Int, val month: Int, val day: Int)

/** Local calendar maths on epoch days (days since 1970-01-01 in local time). */
object LocalDays {
    const val DAY_MILLIS = 86_400_000L
    private val MONTHS = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")

    fun epochDay(utcMillis: Long, tz: UtcOffsetAt): Long =
        (utcMillis + tz.offsetMillis(utcMillis)).floorDiv(DAY_MILLIS)

    /** The Monday of [epochDay]'s week (1970-01-01 was a Thursday). */
    fun mondayOf(epochDay: Long): Long = epochDay - (epochDay + 3).mod(7L)

    /** UTC instant of local midnight starting [epochDay]. */
    fun startOfDayUtc(epochDay: Long, tz: UtcOffsetAt): Long {
        val local = epochDay * DAY_MILLIS
        return local - tz.offsetMillis(local - tz.offsetMillis(local))
    }

    /** Proleptic Gregorian date for an epoch day (H. Hinnant's civil_from_days). */
    fun civil(epochDay: Long): CivilDate {
        val z = epochDay + 719_468
        val era = z.floorDiv(146_097L)
        val doe = z - era * 146_097
        val yoe = (doe - doe / 1_460 + doe / 36_524 - doe / 146_096) / 365
        val doy = doe - (365 * yoe + yoe / 4 - yoe / 100)
        val mp = (5 * doy + 2) / 153
        val day = (doy - (153 * mp + 2) / 5 + 1).toInt()
        val month = (if (mp < 10) mp + 3 else mp - 9).toInt()
        val year = (yoe + era * 400 + if (month <= 2) 1 else 0).toInt()
        return CivilDate(year, month, day)
    }

    /** "3 Nov". */
    fun dayMonth(epochDay: Long): String = civil(epochDay).let { "${it.day} ${MONTHS[it.month - 1]}" }

    /** "3 Nov 2026". */
    fun fullDate(epochDay: Long): String = "${dayMonth(epochDay)} ${civil(epochDay).year}"

    /** "Today", "Yesterday", otherwise "3 Nov", with the year once it isn't this one. */
    fun friendlyDay(epochDay: Long, todayEpochDay: Long): String = when {
        epochDay == todayEpochDay -> "Today"
        epochDay == todayEpochDay - 1 -> "Yesterday"
        civil(epochDay).year == civil(todayEpochDay).year -> dayMonth(epochDay)
        else -> fullDate(epochDay)
    }

    /** "Nov 2026". */
    fun monthYear(year: Int, month: Int): String = "${MONTHS[month - 1]} $year"
}
