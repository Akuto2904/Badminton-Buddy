package com.example.badmintonbuddy

import com.example.badmintonbuddy.db.DrillHistory

/** One entry of the history: a footwork drill, a training plan session with its drills, or a scored match. */
sealed interface RecentActivity {
    val timestampMillis: Long

    /** Different for every entry of a list. */
    val key: String
        get() = when (this) {
            is Drill -> "drill-${session.id}"
            is Plan -> "plan-${workout.played.log.id}"
            is Match -> "match-${match.id}"
        }

    data class Drill(val session: TrainingSessionDetail) : RecentActivity {
        override val timestampMillis: Long get() = session.completedAtMillis
    }

    data class Plan(val workout: PlanWorkout) : RecentActivity {
        override val timestampMillis: Long get() = workout.played.log.finishedAtMillis
    }

    data class Match(val match: SavedMatch) : RecentActivity {
        override val timestampMillis: Long get() = match.updatedAtMillis
    }

    companion object {
        /** Drills and matches merged newest-first; matches use their last update (e.g. an added game). */
        fun merge(
            drills: List<DrillHistory>, matches: List<SavedMatch>, limit: Int = 5, plans: List<PlayedPlanSession> = emptyList()
        ): List<RecentActivity> =
            (PlanWorkouts.group(drills.map(TrainingSessionDetail::from), plans) + matches.filter { it.sets.isNotEmpty() }.map(::Match))
                .sortedByDescending { it.timestampMillis }
                .take(limit.coerceAtLeast(0))

        /** "Lin 2–1 Chen", or "Lin 1–0 Chen (in progress)". */
        fun matchTitle(match: SavedMatch): String =
            "${match.label(Side.A)} ${match.setsA}–${match.setsB} ${match.label(Side.B)}" + if (match.completed) "" else " (in progress)"

        /** "Singles • 21–17 19–21 21–15" */
        fun matchDetail(match: SavedMatch): String =
            "${match.config.matchType.label} • " + match.sets.joinToString(" ") { "${it.pointsA}–${it.pointsB}" }

        /** "40 reps", or "40 reps in 2 sets". */
        fun drillTitle(session: TrainingSessionDetail): String =
            counted(session.totalReps, "rep") + if (session.totalSets > 1) " in ${session.totalSets} sets" else ""

        /** "4 drills • 144 reps • 6m 20s", omitting what wasn't recorded. */
        fun planDetail(workout: PlanWorkout): String = listOfNotNull(
            counted(workout.drills.size, "drill"),
            counted(workout.reps, "rep"),
            workout.activeSeconds.takeIf { it > 0 }?.let(SessionMetrics::formatDuration)
        ).joinToString(" • ")

        /** "2m 05s • 2.4 m/s average", omitting anything not recorded. */
        fun drillDetail(session: TrainingSessionDetail): String = listOfNotNull(
            session.activeSeconds?.let(SessionMetrics::formatDuration),
            session.averageSpeedMs?.let { "${formatSpeed(it)} average" }
        ).joinToString(" • ").ifEmpty { "${formatIntervalSeconds(session.paceSeconds.toDouble())} s per move" }
    }
}
