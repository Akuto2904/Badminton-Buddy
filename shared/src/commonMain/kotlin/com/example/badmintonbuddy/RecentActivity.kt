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

        /** "Singles • Lin 2–1 Chen • 21–17 19–21 21–15" */
        fun matchSummary(match: SavedMatch): String =
            "${match.config.matchType.label} • ${match.label(Side.A)} ${match.setsA}–${match.setsB} ${match.label(Side.B)}" +
                " • " + match.sets.joinToString(" ") { "${it.pointsA}–${it.pointsB}" }

        /** "Rep Limit • 2 sets • 40 reps" */
        fun drillSummary(session: TrainingSessionDetail): String =
            "${session.goalMode} • ${session.totalSets} set${if (session.totalSets == 1) "" else "s"} • ${session.totalReps} reps"

        /** "2m 05s • 25.0 moves/min • avg 2.4 m/s", omitting anything not recorded. */
        fun drillStats(session: TrainingSessionDetail): String = listOfNotNull(
            session.activeSeconds?.let(SessionMetrics::formatDuration),
            session.movesPerMinute?.let { SessionMetrics.formatRate(it) },
            session.movementPulses?.takeIf { session.movesPerMinute == null }?.let { "$it moves" },
            session.averageSpeedMs?.let { "avg ${formatSpeed(it)}" }
        ).joinToString(" • ").ifEmpty { "Pace ${formatIntervalSeconds(session.paceSeconds.toDouble())} s per move" }
    }
}
