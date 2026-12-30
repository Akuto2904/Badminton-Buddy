package com.example.badmintonbuddy

/** What Home's main button suggests today. */
sealed interface TodaysSession {
    /** The usual drill, while the history says nothing more useful. */
    data object QuickStart : TodaysSession

    /** A drill that calls the player's slowest corner more often, at the pace of their last drill. */
    data class SlowestCorner(val corner: CourtDirection, val averageMs: Float, val paceSeconds: Float) : TodaysSession

    /** [everPlayed] is false when no match has been scored yet. */
    data class Match(val everPlayed: Boolean) : TodaysSession

    companion object {
        /** Until this many drills, Home just offers Quick start. */
        const val MIN_DRILLS = 3
        /** A match is suggested after this many days without one. */
        const val MATCH_DUE_DAYS = 14

        /**
         * The slowest corner by average speed over the last 4 weeks, as Progress works it out, or a match when
         * none was played lately. When both apply they take turns by day, so today's suggestion stays put.
         * Reaction time is never judged.
         */
        fun of(
            sessions: List<TrainingSessionDetail>,
            matches: List<SavedMatch>,
            todayEpochDay: Long,
            tz: UtcOffsetAt
        ): TodaysSession {
            if (sessions.size < MIN_DRILLS) return QuickStart
            val lastMatchDay = matches.maxOfOrNull { LocalDays.epochDay(it.updatedAtMillis, tz) }
            val match = Match(everPlayed = lastMatchDay != null)
                .takeIf { lastMatchDay == null || todayEpochDay - lastMatchDay >= MATCH_DUE_DAYS }
            val corner = slowestCorner(sessions, todayEpochDay, tz)
            return when {
                match != null && corner != null -> if (todayEpochDay % 2 == 0L) corner else match
                else -> corner ?: match ?: QuickStart
            }
        }

        private fun slowestCorner(sessions: List<TrainingSessionDetail>, todayEpochDay: Long, tz: UtcOffsetAt): SlowestCorner? {
            val from = ProgressStats.weeksFor(ProgressRange.LAST_4_WEEKS, todayEpochDay, null).first()
            val comparison = ProgressStats.cornerComparison(sessions.filter { LocalDays.epochDay(it.completedAtMillis, tz) in from..todayEpochDay })
            val slowest = comparison.corners.firstOrNull { it.direction == comparison.weakest } ?: return null
            return SlowestCorner(slowest.direction, slowest.averageMs ?: return null, sessions.maxBy { it.completedAtMillis }.paceSeconds)
        }
    }
}
