package com.example.badmintonbuddy

import kotlin.random.Random

/** One cue: the corner to move to, the shot to play there, and whether a fake is flashed first. */
data class Cue(
    val corner: CourtDirection,
    val shot: ShotType? = null,
    val hasFake: Boolean = false
)

/** Where a drill is when it asks for its next cue. */
data class CuePosition(
    /** The corner on screen, or null at the start of a set and after a pause. */
    val previous: CourtDirection?,
    /** Cues already played in this set, so sources need no state of their own to survive a pause. */
    val cuesPlayed: Int
)

/** The drill engine's "pick the next cue" step. */
interface CueSource {
    /** The next cue, or null when there is nothing to play. */
    fun next(position: CuePosition): Cue?

    /** The wrong corner to flash before [cue]; only asked for when [Cue.hasFake] is set. */
    fun fakeCorner(cue: Cue): CourtDirection? = null
}

/** Random corners from [pool], never the same twice in a row when there is a choice, with optional fakes. */
internal open class RandomCues(
    protected val pool: List<CourtDirection>,
    private val fakesEnabled: Boolean,
    private val callShots: Boolean,
    protected val random: Random
) : CueSource {
    protected open fun pickCorner(previous: CourtDirection?): CourtDirection? =
        DrillRules.nextDirection(pool, previous, focus = null, random = random)

    override fun next(position: CuePosition): Cue? {
        val corner = pickCorner(position.previous) ?: return null
        val hasFake = fakesEnabled && pool.size > 1 && random.nextFloat() < FAKE_SHARE
        // Only draws when shots are on, so other drills keep the same random sequence as before.
        val shot = if (callShots) ShotType.forCorner(corner).random(random) else null
        return Cue(corner, shot, hasFake)
    }

    override fun fakeCorner(cue: Cue): CourtDirection? {
        if (pool.none { it != cue.corner }) return null
        var fake = pool.random(random)
        while (fake == cue.corner) fake = pool.random(random)
        return fake
    }

    private companion object { const val FAKE_SHARE = 0.35f }
}

/** Random corners with [focus] favoured ("Train this corner" on Progress). */
internal class WeightedCues(
    pool: List<CourtDirection>,
    private val focus: CourtDirection,
    fakesEnabled: Boolean,
    callShots: Boolean,
    random: Random
) : RandomCues(pool, fakesEnabled, callShots, random) {
    override fun pickCorner(previous: CourtDirection?): CourtDirection? =
        DrillRules.nextDirection(pool, previous, focus, random)
}

/** Plays [steps] in order and loops. Every set starts at the first step; a resumed set carries on. */
internal class PatternCues(
    private val steps: List<PatternStep>,
    private val callShots: Boolean
) : CueSource {
    override fun next(position: CuePosition): Cue? {
        if (steps.isEmpty()) return null
        val step = steps[position.cuesPlayed.mod(steps.size)]
        return Cue(step.corner, if (callShots) step.shot else null)
    }
}

/** The source for [config]. Rebuilt for each cue, so setup changes apply straight away. */
internal fun cueSourceFor(
    config: DrillConfig,
    callShots: Boolean,
    random: Random,
    /** Recent reaction times, for Smart mode. */
    reactions: Map<CourtDirection, CornerReactionTotal> = emptyMap()
): CueSource {
    val pool = config.selectedDirections.toList()
    val focus = config.focusDirection
    return when {
        config.pattern != null -> PatternCues(config.pattern.steps, callShots)
        focus != null -> WeightedCues(pool, focus, config.fakeCuesEnabled, callShots, random)
        config.smart -> SmartCues(pool, reactions, config.fakeCuesEnabled, callShots, random)
        else -> RandomCues(pool, config.fakeCuesEnabled, callShots, random)
    }
}
