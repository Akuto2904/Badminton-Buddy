package com.example.badmintonbuddy

/** What Today's main button suggests. */
sealed interface TodaysSession {
    /** The usual drill, while the history says nothing more useful. */
    data object QuickStart : TodaysSession

    /** A drill that calls the player's weakest corner more often, at the pace of their last drill. See [CornerComparison.gap]. */
    data class WeakestCorner(val corner: CourtDirection, val gap: Float, val paceSeconds: Float) : TodaysSession

    /** [everPlayed] is false when no match has been scored yet. */
    data class Match(val everPlayed: Boolean) : TodaysSession

    /** The next session of the active training plan. [day] is the chosen day it falls on. */
    data class Plan(val enrollment: PlanEnrollment, val session: PlanSession, val day: Long?) : TodaysSession

    companion object {
        /** Until this many drills, Today just offers Quick start. */
        const val MIN_DRILLS = 3
        /** A match is suggested after this many days without one. */
        const val MATCH_DUE_DAYS = 14

        /**
         * A training plan comes first: its next session waits, also on other days. Without one it
         * is the weakest corner by average speed over the last 4 weeks, as Progress works it out, or a match when
         * none was played lately. When both apply they take turns by day, so today's suggestion stays put.
         * Reaction time is never judged.
         */
        fun of(
            sessions: List<TrainingSessionDetail>,
            matches: List<SavedMatch>,
            todayEpochDay: Long,
            tz: UtcOffsetAt,
            plan: ActivePlan? = null
        ): TodaysSession {
            plan?.enrollment?.nextSession?.let { return Plan(plan.enrollment, it, plan.nextDay(todayEpochDay, tz)) }
            if (sessions.size < MIN_DRILLS) return QuickStart
            val lastMatchDay = matches.maxOfOrNull { LocalDays.epochDay(it.updatedAtMillis, tz) }
            val match = Match(everPlayed = lastMatchDay != null)
                .takeIf { lastMatchDay == null || todayEpochDay - lastMatchDay >= MATCH_DUE_DAYS }
            val corner = weakestCorner(sessions, todayEpochDay, tz)
            return when {
                match != null && corner != null -> if (todayEpochDay % 2 == 0L) corner else match
                else -> corner ?: match ?: QuickStart
            }
        }

        private fun weakestCorner(sessions: List<TrainingSessionDetail>, todayEpochDay: Long, tz: UtcOffsetAt): WeakestCorner? {
            val from = ProgressStats.weeksFor(ProgressRange.LAST_4_WEEKS, todayEpochDay, null).first()
            val comparison = ProgressStats.cornerComparison(sessions.filter { LocalDays.epochDay(it.completedAtMillis, tz) in from..todayEpochDay })
            return WeakestCorner(comparison.weakest ?: return null, comparison.gap, sessions.maxBy { it.completedAtMillis }.paceSeconds)
        }
    }
}
