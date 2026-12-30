package com.example.badmintonbuddy

import kotlin.random.Random

/**
 * How fast the player gets to a corner. Unlike the averages on screen, a cue they didn't move for counts as
 * 0 m/s; otherwise a corner they never get to would look like one there is no data for.
 */
data class CornerSpeed(val cues: Int, val averageMs: Double) {
    companion object {
        fun of(rows: List<DirectionSpeed>, still: Map<CourtDirection, Int>): Map<CourtDirection, CornerSpeed> = combine(
            rows.map { mapOf(it.direction to CornerSpeed(it.moves, it.averageMs.toDouble())) } +
                still.map { (corner, cues) -> mapOf(corner to CornerSpeed(cues, 0.0)) }
        )

        /** The average over several drills, each counted once per cue. */
        fun combine(drills: List<Map<CourtDirection, CornerSpeed>>): Map<CourtDirection, CornerSpeed> =
            drills.flatMap { it.entries }.filter { it.value.cues > 0 }.groupBy({ it.key }, { it.value }).mapValues { (_, speeds) ->
                val cues = speeds.sumOf { it.cues }
                CornerSpeed(cues, speeds.sumOf { it.averageMs * it.cues } / cues)
            }
    }
}

/** Turns average speeds into how often Smart mode sends the player to each corner. */
internal object SmartWeights {
    /** How many of the latest drills with measured speeds are used. */
    const val SESSIONS = 10
    /** Smart mode has weights once every corner has been called this many times. */
    const val MIN_CUES = 5
    /** A corner gets between half and twice the share it would have if all were equal. */
    const val MIN_FACTOR = 0.5
    const val MAX_FACTOR = 2.0
    /** No corner can follow itself, so none can reach half of all cues; this only matters with 3 or 4 corners. */
    const val MAX_SHARE = 0.45

    /**
     * The speeds to go by: this drill's own once it has enough for every corner of [pool], so Smart mode
     * follows how the player moves today. Until then earlier drills count as well.
     */
    fun speeds(
        pool: List<CourtDirection>,
        current: Map<CourtDirection, CornerSpeed>,
        earlier: List<Map<CourtDirection, CornerSpeed>>
    ): Map<CourtDirection, CornerSpeed> =
        if (enough(pool, current)) current else CornerSpeed.combine(earlier + current)

    private fun enough(pool: List<CourtDirection>, speeds: Map<CourtDirection, CornerSpeed>) =
        pool.all { (speeds[it]?.cues ?: 0) >= MIN_CUES }

    /**
     * Each corner's share of cues: half the speed of similar corners means twice the share, within the limits above.
     * Null (play evenly) until every corner of [pool] has enough cues, and with fewer than 3 corners,
     * where the no-repeat rule leaves nothing to choose.
     */
    fun shares(pool: List<CourtDirection>, speeds: Map<CourtDirection, CornerSpeed>): Map<CourtDirection, Double>? {
        if (pool.size < 3 || !enough(pool, speeds)) return null
        val slowness = slowness(pool.associateWith { speeds.getValue(it).averageMs })
        val even = 1.0 / pool.size
        val low = MIN_FACTOR * even
        val high = minOf(MAX_FACTOR * even, MAX_SHARE)
        fun scaled(scale: Double) = slowness.mapValues { (_, value) -> (value * scale).coerceIn(low, high) }
        // Find the scale at which the limited shares add up to 1.
        var from = 0.0
        var to = high / slowness.values.min()
        repeat(60) {
            val middle = (from + to) / 2
            if (scaled(middle).values.sum() < 1.0) from = middle else to = middle
        }
        return scaled(to)
    }

    /**
     * How slow the player is to each corner against the average of it and the one opposite. Middle corners are
     * a shorter move with a lower speed, so against all corners they would nearly always look slow. A corner
     * with nothing similar to compare with is held against the whole pool: one whose opposite isn't trained,
     * or where the player hardly moves to either.
     */
    private fun slowness(averages: Map<CourtDirection, Double>): Map<CourtDirection, Double> {
        // Below the slowest speed that counts as a move there is no real difference (and 0 can't be divided by).
        val still = MovementSpeedTracker.MIN_MOVE_SPEED_MS.toDouble()
        val overall = averages.values.average().coerceAtLeast(still)
        return averages.mapValues { (corner, average) ->
            val pair = averages[corner.opposite]?.let { (it + average) / 2 }?.takeIf { it >= still }
            (pair ?: overall) / average.coerceAtLeast(still)
        }
    }

    /**
     * Weights for picking among the corners other than the last one, chosen so that each corner's long-run
     * share is the one in [shares]. Using the shares directly would give slow corners less than intended,
     * because a corner that comes up often is also ruled out more often.
     */
    fun pickWeights(shares: Map<CourtDirection, Double>): Map<CourtDirection, Double> {
        var weights = shares
        repeat(200) {
            val next = shares.mapValues { (corner, share) -> share / (1.0 - weights.getValue(corner)) }
            val total = next.values.sum()
            weights = next.mapValues { it.value / total }
        }
        return weights
    }
}

/** Random corners that favour the ones the player gets to slowly. */
internal class SmartCues(
    pool: List<CourtDirection>,
    speeds: Map<CourtDirection, CornerSpeed>,
    fakesEnabled: Boolean,
    callShots: Boolean,
    random: Random
) : RandomCues(pool, fakesEnabled, callShots, random) {
    private val weights = SmartWeights.shares(pool, speeds)?.let(SmartWeights::pickWeights)

    override fun pickCorner(previous: CourtDirection?): CourtDirection? {
        val weights = weights ?: return super.pickCorner(previous)
        val choices = pool.filter { it != previous }
        var left = random.nextDouble() * choices.sumOf(weights::getValue)
        return choices.firstOrNull { left -= weights.getValue(it); left < 0 } ?: choices.last()
    }
}
