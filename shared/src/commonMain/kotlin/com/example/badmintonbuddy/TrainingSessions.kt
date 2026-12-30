package com.example.badmintonbuddy

import com.example.badmintonbuddy.db.DrillHistory

const val TRAINING_HISTORY_DESTINATION = "Training History"
const val TRAINING_SESSION_DESTINATION_PREFIX = "training-session:"

fun trainingSessionDestination(id: Long) = "$TRAINING_SESSION_DESTINATION_PREFIX$id"

/** A training plan session in the history; the id of its [PlanSessionLog] follows. */
const val PLAN_WORKOUT_DESTINATION_PREFIX = "plan-session:"

fun planWorkoutDestination(logId: Long) = "$PLAN_WORKOUT_DESTINATION_PREFIX$logId"

/** Movement-rate maths, safe for zero movement, no sensor and very short sessions. */
object SessionMetrics {
    /** Below this much active time a per-minute rate would be meaningless (e.g. 2 moves in 1 s = 120/min). */
    const val MIN_ACTIVE_SECONDS_FOR_RATE = 10L

    /** Detected movements per minute of active drilling, or null when it can't be measured fairly. */
    fun movesPerMinute(movementPulses: Int, activeSeconds: Long, sensorActive: Boolean): Float? {
        if (!sensorActive || activeSeconds < MIN_ACTIVE_SECONDS_FOR_RATE) return null
        return movementPulses.coerceAtLeast(0) * 60f / activeSeconds
    }

    fun formatRate(movesPerMinute: Float?): String =
        movesPerMinute?.let { "${(it * 10f + 0.5f).toInt() / 10f} moves/min" } ?: "Not enough data"

    fun formatDuration(seconds: Long): String {
        val s = seconds.coerceAtLeast(0)
        return if (s >= 3600) "${s / 3600}h ${(s % 3600) / 60}m" else "${s / 60}m ${(s % 60).toString().padStart(2, '0')}s"
    }

    /**
     * "FRONT_LEFT:3:24:31;FRONT_LEFT:still:2;…" (moves, then average and top speed in tenths of m/s; and
     * cues the player didn't move for). Locale-proof, compact.
     */
    fun encodeDirectionSpeeds(rows: List<DirectionSpeed>, still: Map<CourtDirection, Int> = emptyMap()): String =
        (rows.map { "${it.direction.name}:${it.moves}:${toTenths(it.averageMs)}:${toTenths(it.topMs)}" } +
            still.map { (corner, count) -> "${corner.name}:$STILL:$count" }).joinToString(";")

    /** The cues without a move in [encoded]. Empty for drills saved without them. */
    fun decodeStill(encoded: String): Map<CourtDirection, Int> = encoded.split(';').mapNotNull { entry ->
        val parts = entry.split(':')
        if (parts.size != 3 || parts[1] != STILL) return@mapNotNull null
        val corner = CourtDirection.entries.firstOrNull { it.name == parts[0] } ?: return@mapNotNull null
        parts[2].toIntOrNull()?.takeIf { it > 0 }?.let { corner to it }
    }.toMap()

    private const val STILL = "still"

    /** Tolerant decode of the measured moves: malformed or unknown entries are skipped rather than failing the screen. */
    fun decodeDirectionSpeeds(encoded: String): List<DirectionSpeed> =
        encoded.split(';').mapNotNull { entry ->
            val parts = entry.split(':')
            if (parts.size != 4) return@mapNotNull null
            val direction = CourtDirection.entries.firstOrNull { it.name == parts[0] } ?: return@mapNotNull null
            val moves = parts[1].toIntOrNull() ?: return@mapNotNull null
            val avg = parts[2].toIntOrNull() ?: return@mapNotNull null
            val top = parts[3].toIntOrNull() ?: return@mapNotNull null
            DirectionSpeed(direction, moves, avg / 10f, top / 10f)
        }.filter { it.moves > 0 && it.averageMs > 0f }

    /** A row for each of the drill's [directions], in court order; those without a measured move show zeros. */
    fun directionFigures(directions: Collection<CourtDirection>, measured: List<DirectionSpeed>): List<DirectionSpeed> =
        CourtDirection.entries.mapNotNull { direction ->
            measured.firstOrNull { it.direction == direction }
                ?: DirectionSpeed(direction, 0, 0f, 0f).takeIf { direction in directions }
        }

    /**
     * A stored speed only counts as a measurement when it is at least a real move's peak; null, NaN, 0
     * or below-threshold values (sensor off / nothing measured) become null so they show as no average.
     */
    fun measuredSpeed(value: Double?): Float? =
        value?.toFloat()?.takeIf { !it.isNaN() && it >= MovementSpeedTracker.MIN_MOVE_SPEED_MS }

    private fun toTenths(value: Float): Int = (value * 10f + 0.5f).toInt().coerceAtLeast(0)
}

/** Everything about a finished drill beyond the original summary columns. */
data class SessionExtras(
    val activeSeconds: Long,
    val targetReps: Int,
    val targetDurationSeconds: Int,
    val directions: Set<CourtDirection>,
    val fakeCuesEnabled: Boolean,
    val sensorActive: Boolean,
    val movementPulses: Int,
    val speed: MovementSpeedSummary?,
    /** Null when reactions weren't measured. */
    val reactions: ReactionSummary? = null
)

/** A drill that is over: what its summary shows and what goes into the history. */
data class FinishedDrill(
    val config: DrillConfig,
    /** Sets that had at least one call; fewer than planned when the drill was ended early. */
    val setsPlayed: Int,
    val totalReps: Int,
    /** When it finished, or when it was paused if it was ended from a pause. Also the time of its history row. */
    val finishedAtMillis: Long,
    /** Ended by hand before its goal. An Endless drill has no goal to miss. */
    val endedEarly: Boolean,
    val extras: SessionExtras,
    /** Why there are no reaction times, when there is a reason to tell. */
    val reactionExclusion: ReactionExclusion? = null
) {
    /** Null without a sensor or for very short drills. */
    val movesPerMinute: Float?
        get() = SessionMetrics.movesPerMinute(extras.movementPulses, extras.activeSeconds, extras.sensorActive)
}

/** A Training History row mapped for display. Fields that weren't recorded are null. */
data class TrainingSessionDetail(
    val id: Long,
    val completedAtMillis: Long,
    val goalMode: String,
    val totalSets: Int,
    val totalReps: Int,
    val paceSeconds: Float,
    val zonesCount: Int,
    /** False for sessions saved before details were recorded. */
    val hasDetails: Boolean,
    val activeSeconds: Long?,
    val goalDescription: String?,
    val directions: List<CourtDirection>,
    val fakeCuesEnabled: Boolean?,
    val sensorActive: Boolean?,
    val movementPulses: Int?,
    val movesPerMinute: Float?,
    val measuredMoves: Int,
    val averageSpeedMs: Float?,
    val topSpeedMs: Float?,
    val perDirection: List<DirectionSpeed>,
    /** Null when reactions weren't measured. */
    val reactions: ReactionSummary? = null,
    /** Fewer reps or less time than the goal of the sets it played. */
    val endedEarly: Boolean = false
) {
    /** What session details show per direction: every direction drilled if the sensor was on. */
    val directionFigures: List<DirectionSpeed>
        get() = SessionMetrics.directionFigures(if (sensorActive == true) directions else emptyList(), perDirection)

    companion object {
        fun from(row: DrillHistory): TrainingSessionDetail {
            val detailed = row.detailVersion >= 1
            val sensor = row.sensorActive != 0L
            return TrainingSessionDetail(
                id = row.id,
                completedAtMillis = row.completedAtMillis,
                goalMode = row.goalMode,
                totalSets = row.totalSets.toInt(),
                totalReps = row.totalReps.toInt(),
                paceSeconds = row.paceSeconds.toFloat(),
                zonesCount = row.zonesCount.toInt(),
                hasDetails = detailed,
                activeSeconds = row.activeSeconds.takeIf { detailed },
                goalDescription = if (detailed) {
                    goalText(row.goalMode, row.targetReps.toInt(), row.targetDurationSeconds.toInt())
                } else null,
                directions = CourtDirection.decode(row.directionsCsv),
                fakeCuesEnabled = (row.fakeCuesEnabled != 0L).takeIf { detailed },
                sensorActive = sensor.takeIf { detailed },
                movementPulses = row.movementPulses.toInt().takeIf { detailed && sensor },
                movesPerMinute = if (detailed) {
                    SessionMetrics.movesPerMinute(row.movementPulses.toInt(), row.activeSeconds, sensor)
                } else null,
                measuredMoves = row.measuredMoves.toInt(),
                averageSpeedMs = SessionMetrics.measuredSpeed(row.averageSpeedMs),
                topSpeedMs = SessionMetrics.measuredSpeed(row.topSpeedMs),
                perDirection = SessionMetrics.decodeDirectionSpeeds(row.directionSpeeds),
                reactions = reactions(row),
                endedEarly = detailed && endedEarly(row)
            )
        }

        private fun endedEarly(row: DrillHistory): Boolean = when (row.goalMode) {
            DrillGoalMode.REPS.displayName -> row.totalReps < row.targetReps * row.totalSets
            DrillGoalMode.TIME.displayName -> row.activeSeconds < row.targetDurationSeconds * row.totalSets
            else -> false
        }

        private fun reactions(row: DrillHistory): ReactionSummary? {
            fun count(value: Long?) = (value ?: 0L).toInt().coerceAtLeast(0)
            if (row.reactionValid == null) return null
            return ReactionSummary(
                medianMs = row.reactionMedianMs?.toInt()?.takeIf { it > 0 },
                bestMs = row.reactionBestMs?.toInt()?.takeIf { it > 0 },
                valid = count(row.reactionValid),
                anticipated = count(row.reactionAnticipated),
                missed = count(row.reactionMissed),
                perCorner = ReactionStats.decode(row.directionReactions),
                fakesShown = count(row.fakesShown),
                fakesFooled = count(row.fakesFooled)
            )
        }
    }
}

/** What a drill was aiming for, such as "20 reps per set". [goalMode] is a [DrillGoalMode.displayName], as stored. */
internal fun goalText(goalMode: String, targetReps: Int, targetSeconds: Int): String = when (goalMode) {
    DrillGoalMode.REPS.displayName -> "$targetReps reps per set"
    DrillGoalMode.TIME.displayName -> "${SessionMetrics.formatDuration(targetSeconds.toLong())} per set"
    else -> "Endless (no limit)"
}
