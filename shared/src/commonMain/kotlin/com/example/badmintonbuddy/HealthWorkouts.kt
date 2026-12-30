package com.example.badmintonbuddy

import kotlin.math.abs
import kotlinx.serialization.Serializable

/** One exercise session for Health Connect. Titles are generic: no player names ever leave the app this way. */
data class HealthWorkout(
    /** Stable for the life of the drill or match, so writing it again replaces it instead of adding a copy. */
    val clientRecordId: String,
    /** Health Connect keeps whichever copy has the higher version. */
    val clientRecordVersion: Long,
    val title: String,
    val startMillis: Long,
    val startOffsetSeconds: Int,
    val endMillis: Long,
    val endOffsetSeconds: Int,
    /** The start (and for some old matches the end) was worked out from the saved record, not observed. */
    val timesEstimated: Boolean
)

/** When something was actually played, by the phone's clock. */
@Serializable
data class PlaySpan(val start: Long, val end: Long)

/**
 * Maps finished drills, training plan sessions and matches to Health Connect sessions.
 *
 * Record IDs use the time a drill finished or a match was first saved, not the database row ID: row IDs
 * start again after a reinstall and are renumbered by a backup restore, which would overwrite or
 * duplicate older workouts. These times are kept by backups.
 */
object HealthWorkouts {
    const val DRILL_TITLE = "Footwork drill"
    const val PLAN_TITLE = "Footwork session"
    const val MATCH_TITLE = "Badminton match"

    /** Play that resumes within this time belongs to the same workout; later play is a separate one. */
    const val SAME_SITTING_MILLIS = 60 * 60_000L

    /** A drill is saved the moment it finishes, so its observed end is within this of its saved time. */
    private const val DRILL_MATCH_MILLIS = 10_000L
    private const val MIN_DURATION_MILLIS = 1_000L
    /** Used only for matches scored before start times were recorded. */
    private const val ESTIMATED_GAME_MILLIS = 12 * 60_000L
    private const val LONGEST_ESTIMATED_MATCH_MILLIS = 3 * 60 * 60_000L

    fun drillRecordId(completedAtMillis: Long) = "drill-$completedAtMillis"

    fun planRecordId(finishedAtMillis: Long) = "plan-$finishedAtMillis"

    /** [sitting] 0 is the match itself; a game added on another day is 1, 2… */
    fun matchRecordId(createdAtMillis: Long, sitting: Int = 0) =
        if (sitting == 0) "match-$createdAtMillis" else "match-$createdAtMillis-${sitting + 1}"

    /** The drill or match a record belongs to: "match-5-2" → "match-5". */
    fun sourceId(clientRecordId: String): String = clientRecordId.split('-').take(2).joinToString("-")

    fun fromDrill(drill: TrainingSessionDetail, observed: List<PlaySpan>, tz: UtcOffsetAt): HealthWorkout {
        val (span, estimated) = drillSpan(drill, observed)
        return workout(drillRecordId(span.end), DRILL_TITLE, span, estimated, tz)
    }

    /** One workout from the start of the first drill to the end of the last, with the rests between them. */
    fun fromPlan(session: PlanWorkout, observed: List<PlaySpan>, tz: UtcOffsetAt): HealthWorkout {
        val spans = session.drills.map { drillSpan(it, observed) }
        val (first, estimated) = spans.minBy { (span, _) -> span.start }
        return workout(
            planRecordId(session.played.log.finishedAtMillis), PLAN_TITLE,
            PlaySpan(first.start, spans.maxOf { (span, _) -> span.end }), estimated, tz
        )
    }

    /** When a drill was played, and whether its start had to be estimated. */
    private fun drillSpan(drill: TrainingSessionDetail, observed: List<PlaySpan>): Pair<PlaySpan, Boolean> {
        val end = drill.completedAtMillis
        val span = observed.filter { abs(it.end - end) <= DRILL_MATCH_MILLIS }.minByOrNull { abs(it.end - end) }
        return PlaySpan(span?.start ?: (end - estimatedDrillMillis(drill)), end) to (span == null)
    }

    /** One workout per sitting; empty until the match is finished. */
    fun fromMatch(match: SavedMatch, observed: List<PlaySpan>, tz: UtcOffsetAt): List<HealthWorkout> {
        if (!match.completed || match.sets.isEmpty()) return emptyList()
        val spans = observed.ifEmpty { listOf(estimatedMatchSpan(match)) }
        return spans.mapIndexed { sitting, span ->
            workout(matchRecordId(match.createdAtMillis, sitting), MATCH_TITLE, span, estimated = observed.isEmpty(), tz)
        }
    }

    /** Adds newly observed play to a match: extends the last sitting, or starts another after a long break. */
    fun addSpan(spans: List<PlaySpan>, played: PlaySpan): List<PlaySpan> {
        val last = spans.lastOrNull() ?: return listOf(played)
        if (played.start - last.end > SAME_SITTING_MILLIS) return spans + played
        return spans.dropLast(1) + PlaySpan(minOf(last.start, played.start), maxOf(last.end, played.end))
    }

    private fun workout(id: String, title: String, span: PlaySpan, estimated: Boolean, tz: UtcOffsetAt): HealthWorkout {
        // Health Connect refuses a session that doesn't end after it starts.
        val start = minOf(span.start, span.end - MIN_DURATION_MILLIS)
        return HealthWorkout(
            clientRecordId = id,
            // An estimate never replaces a recorded time, e.g. after a reinstall lost the recorded ones.
            clientRecordVersion = if (estimated) 0L else span.end,
            title = title,
            startMillis = start,
            startOffsetSeconds = (tz.offsetMillis(start) / 1000).toInt(),
            endMillis = span.end,
            endOffsetSeconds = (tz.offsetMillis(span.end) / 1000).toInt(),
            timesEstimated = estimated
        )
    }

    /** Active time plus the rests between sets. Pauses weren't recorded. */
    private fun estimatedDrillMillis(drill: TrainingSessionDetail): Long {
        val active = drill.activeSeconds ?: (drill.totalReps * drill.paceSeconds).toLong()
        val rests = (drill.totalSets - 1).coerceAtLeast(0) * DrillRules.REST_SECONDS
        return (active + rests).coerceAtLeast(0L) * 1000L
    }

    /** The first save came at the end of game 1, so the later games' pace gives game 1's length. */
    private fun estimatedMatchSpan(match: SavedMatch): PlaySpan {
        val end = match.updatedAtMillis
        val games = match.sets.size
        val laterGames = end - match.createdAtMillis
        val length = if (games > 1 && laterGames in 1..LONGEST_ESTIMATED_MATCH_MILLIS) {
            laterGames + laterGames / (games - 1)
        } else {
            games * ESTIMATED_GAME_MILLIS
        }
        return PlaySpan(end - length, end)
    }
}
