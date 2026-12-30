package com.example.badmintonbuddy

import com.example.badmintonbuddy.db.DrillHistory

/** One entry in Home's Recent Activity: a logged footwork drill or a scored match. */
sealed interface RecentActivity {
    val timestampMillis: Long

    data class Drill(val session: TrainingSessionDetail) : RecentActivity {
        override val timestampMillis: Long get() = session.completedAtMillis
    }

    data class Match(val match: SavedMatch) : RecentActivity {
        override val timestampMillis: Long get() = match.updatedAtMillis
    }

    companion object {
        /** Drills and matches merged newest-first; matches use their last update (e.g. an added set). */
        fun merge(drills: List<DrillHistory>, matches: List<SavedMatch>, limit: Int = 5): List<RecentActivity> =
            (drills.map { Drill(TrainingSessionDetail.from(it)) } + matches.filter { it.sets.isNotEmpty() }.map(::Match))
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
            "${session.totalReps} rep${if (session.totalReps == 1) "" else "s"}" +
                if (session.totalSets > 1) " in ${session.totalSets} sets" else ""

        /** "2m 05s • 2.4 m/s average", omitting anything not recorded. */
        fun drillDetail(session: TrainingSessionDetail): String = listOfNotNull(
            session.activeSeconds?.let(SessionMetrics::formatDuration),
            session.averageSpeedMs?.let { "${formatSpeed(it)} average" }
        ).joinToString(" • ").ifEmpty { "${formatIntervalSeconds(session.paceSeconds.toDouble())} s per move" }
    }
}
