package com.example.badmintonbuddy

/** The one result a drill's summary leads with. */
data class DrillHeadline(
    val title: String,
    val detail: String,
    /** Worth a trophy: a record, a first, or the weekly goal. */
    val isBest: Boolean = false
) {
    companion object {
        /** A drill with fewer measured moves is too short to set a speed record, or to hold one. */
        const val MIN_MOVES = 10
        /** Beating one or two drills isn't news: "yet" needs this many to beat… */
        const val MIN_EARLIER_DRILLS = 3
        /** …and "this month" this many from the same month. */
        const val MIN_EARLIER_THIS_MONTH = 2

        /**
         * Picks the headline, best news first. [history] and [activityMillis] (when every drill and match
         * was played) may or may not include [drill] itself: only what came before it is compared.
         * Speeds are compared as they are shown, to 0.1 m/s, and only with drills to the same corners (see
         * [LikeForLike]). Reaction time is never judged.
         */
        fun of(
            drill: FinishedDrill,
            history: List<TrainingSessionDetail>,
            activityMillis: List<Long>,
            tz: UtcOffsetAt,
            goalDays: Int = WeeklyGoal.DEFAULT_DAYS
        ): DrillHeadline {
            val reps = counted(drill.totalReps, "rep")
            val time = SessionMetrics.formatDuration(drill.extras.activeSeconds)
            val earlier = history.filter { it.completedAtMillis < drill.finishedAtMillis }
            if (earlier.isEmpty()) return DrillHeadline("First drill done", "$reps in $time", isBest = true)

            val alike = earlier.filter { LikeForLike.corners(it) == drill.extras.directions }
            speedRecord(drill, alike, tz)?.let { return it }

            val mostReps = earlier.maxOf { it.totalReps }
            if (earlier.size >= MIN_EARLIER_DRILLS && drill.totalReps > mostReps) {
                return DrillHeadline("Most reps in one drill", "$reps, up from $mostReps", isBest = true)
            }

            val today = LocalDays.epochDay(drill.finishedAtMillis, tz)
            val earlierDays = activityMillis.filter { it < drill.finishedAtMillis }.map { LocalDays.epochDay(it, tz) }.toSet()
            // Only the day's first drill can meet the goal or lengthen the streak.
            val firstToday = today !in earlierDays
            val goal = WeeklyGoal.of(earlierDays + today, goalDays, today)
            if (firstToday && goal.trained.size == goalDays) {
                return DrillHeadline("Weekly goal met", "${counted(goalDays, "day")} trained this week", isBest = true)
            }

            val streak = ProgressStats.currentStreak(earlierDays + today, today)
            if (firstToday && streak > 1) return DrillHeadline("$streak days in a row", "$reps in $time today")

            return DrillHeadline("$reps done", bestToBeat(drill, alike, tz) ?: "Active for $time")
        }

        private fun speedRecord(drill: FinishedDrill, earlier: List<TrainingSessionDetail>, tz: UtcOffsetAt): DrillHeadline? {
            val average = averageTenths(drill) ?: return null
            fun beats(averages: List<Int>, atLeast: Int, title: String): DrillHeadline? {
                val best = averages.maxOrNull()?.takeIf { averages.size >= atLeast && average > it } ?: return null
                return DrillHeadline(title, "${formatTenths(average)} m/s, up from ${formatTenths(best)} with the same corners", isBest = true)
            }
            return beats(averages(earlier), MIN_EARLIER_DRILLS, "Fastest average yet")
                ?: beats(averages(sameMonth(earlier, drill, tz)), MIN_EARLIER_THIS_MONTH, "Fastest average this month")
        }

        /** An ordinary drill still says what there is to beat. Null when nothing was measured this month. */
        private fun bestToBeat(drill: FinishedDrill, earlier: List<TrainingSessionDetail>, tz: UtcOffsetAt): String? {
            val average = averageTenths(drill) ?: return null
            val best = averages(sameMonth(earlier, drill, tz)).maxOrNull() ?: return null
            return "${formatTenths(average)} m/s on average. " +
                if (average >= best) "That matches your best this month." else "Your best this month with the same corners is ${formatTenths(best)}."
        }

        private fun sameMonth(drills: List<TrainingSessionDetail>, drill: FinishedDrill, tz: UtcOffsetAt): List<TrainingSessionDetail> {
            fun month(millis: Long) = LocalDays.civil(LocalDays.epochDay(millis, tz)).let { it.year to it.month }
            return drills.filter { month(it.completedAtMillis) == month(drill.finishedAtMillis) }
        }

        private fun averageTenths(drill: FinishedDrill): Int? =
            drill.extras.speed?.takeIf { it.moves >= MIN_MOVES }?.let { tenths(it.averageMs) }

        private fun averages(drills: List<TrainingSessionDetail>): List<Int> =
            drills.filter { ProgressStats.qualifiesForSpeed(it) && it.measuredMoves >= MIN_MOVES }.map { tenths(it.averageSpeedMs!!) }

        private fun tenths(speedMs: Float): Int = (speedMs * 10f + 0.5f).toInt()
    }
}
