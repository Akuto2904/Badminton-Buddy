package com.example.badmintonbuddy

import kotlin.random.Random

/** Turns recent reaction times into how often Smart mode sends the player to each corner. */
internal object SmartWeights {
    /** How many of the latest sessions with reaction times are used. */
    const val SESSIONS = 10
    /** A corner gets between half and twice the share it would have if all were equal. */
    const val MIN_FACTOR = 0.5
    const val MAX_FACTOR = 2.0
    /** No corner can follow itself, so none can reach half of all cues; this only matters with 3 or 4 corners. */
    const val MAX_SHARE = 0.45

    /**
     * Each corner's share of cues, in proportion to its median reaction time and within the limits above.
     * Misses are in [reactions] as the slowest reaction (see [ReactionStats.withMisses]).
     * Null (play evenly) until every corner of [pool] has enough of them, and with fewer than 3 corners,
     * where the no-repeat rule leaves nothing to choose.
     */
    fun shares(pool: List<CourtDirection>, reactions: Map<CourtDirection, CornerReactionTotal>): Map<CourtDirection, Double>? {
        if (pool.size < 3) return null
        val medians = pool.associateWith { 
            reactions[it]?.takeIf { total -> total.reactions >= ReactionRules.MIN_SMART_CUES }?.medianMs?.toDouble() ?: return null
        }
        val even = 1.0 / pool.size
        val low = MIN_FACTOR * even
        val high = minOf(MAX_FACTOR * even, MAX_SHARE)
        fun scaled(scale: Double) = medians.mapValues { (_, median) -> (median * scale).coerceIn(low, high) }
        // Find the scale at which the limited shares add up to 1.
        var from = 0.0
        var to = high / medians.values.min()
        repeat(60) {
            val middle = (from + to) / 2
            if (scaled(middle).values.sum() < 1.0) from = middle else to = middle
        }
        return scaled(to)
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

/** Random corners that favour the ones the player has been slow to react to. */
internal class SmartCues(
    pool: List<CourtDirection>,
    reactions: Map<CourtDirection, CornerReactionTotal>,
    fakesEnabled: Boolean,
    callShots: Boolean,
    random: Random
) : RandomCues(pool, fakesEnabled, callShots, random) {
    private val weights = SmartWeights.shares(pool, reactions)?.let(SmartWeights::pickWeights)

    override fun pickCorner(previous: CourtDirection?): CourtDirection? {
        val weights = weights ?: return super.pickCorner(previous)
        val choices = pool.filter { it != previous }
        var left = random.nextDouble() * choices.sumOf(weights::getValue)
        return choices.firstOrNull { left -= weights.getValue(it); left < 0 } ?: choices.last()
    }
}
