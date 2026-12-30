package com.example.badmintonbuddy

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CueSourceTest {
    /** Plays a source as the engine does. */
    private fun play(source: CueSource, count: Int): List<Pair<Cue, CourtDirection?>> {
        var previous: CourtDirection? = null
        return List(count) { index ->
            val cue = source.next(CuePosition(previous, index))!!
            previous = cue.corner
            cue to if (cue.hasFake) source.fakeCorner(cue) else null
        }
    }

    /** The drill loop as it was before cue sources, verbatim apart from the collected result. */
    private fun original(config: DrillConfig, random: Random, count: Int): List<Pair<CourtDirection, CourtDirection?>> {
        val pool = config.selectedDirections.toList()
        var current: CourtDirection? = null
        return List(count) {
            val trueTarget = DrillRules.nextDirection(pool, current, config.focusDirection, random)!!
            val shouldFake = config.fakeCuesEnabled && pool.size > 1 && random.nextFloat() < 0.35f
            var fake: CourtDirection? = null
            if (shouldFake) {
                var fakeTarget = pool.random(random)
                while (fakeTarget == trueTarget) { fakeTarget = pool.random(random) }
                fake = fakeTarget
            }
            current = trueTarget
            trueTarget to fake
        }
    }

    @Test
    fun randomDrillsPlayExactlyTheSameCuesAsBefore() {
        val configs = listOf(
            DrillConfig(),
            DrillConfig(fakeCuesEnabled = true),
            DrillConfig(selectedDirections = CourtDirection.FOUR_CORNERS, fakeCuesEnabled = true),
            DrillConfig(selectedDirections = setOf(CourtDirection.BACK_LEFT), fakeCuesEnabled = true),
            DrillConfig(focusDirection = CourtDirection.BACK_LEFT),
            DrillConfig(focusDirection = CourtDirection.FRONT_RIGHT, fakeCuesEnabled = true)
        )
        for (config in configs) for (seed in listOf(1, 42, 2026)) {
            val expected = original(config, Random(seed), 2_000)
            val actual = play(cueSourceFor(config, callShots = false, Random(seed)), 2_000)
            assertEquals(expected, actual.map { (cue, fake) -> cue.corner to fake }, "$config, seed $seed")
            assertTrue(actual.all { (cue, _) -> cue.shot == null })
        }
    }

    @Test
    fun randomCuesDoNotRepeatAndFakesPointElsewhere() {
        val cues = play(RandomCues(CourtDirection.entries, fakesEnabled = true, callShots = true, Random(3)), 5_000)
        cues.zipWithNext().forEach { (a, b) -> assertNotEquals(a.first.corner, b.first.corner) }
        val fakes = cues.filter { it.second != null }
        assertTrue(fakes.size in 1_500..2_000, "about 35%: ${fakes.size}")
        assertTrue(fakes.all { (cue, fake) -> cue.corner != fake })
    }

    @Test
    fun calledShotsSuitTheCornerAndAllTurnUp() {
        val cues = play(RandomCues(CourtDirection.entries, fakesEnabled = false, callShots = true, Random(3)), 2_000).map { it.first }
        assertTrue(cues.all { it.shot in ShotType.forCorner(it.corner) })
        CourtDirection.entries.forEach { corner ->
            assertEquals(ShotType.forCorner(corner).toSet(), cues.filter { it.corner == corner }.mapNotNull { it.shot }.toSet())
        }
    }

    @Test
    fun patternsPlayInOrderAndLoop() {
        val steps = listOf(
            PatternStep(CourtDirection.BACK_LEFT, ShotType.SMASH),
            PatternStep(CourtDirection.FRONT_LEFT, ShotType.KILL),
            PatternStep(CourtDirection.FRONT_LEFT)
        )
        val cues = play(PatternCues(steps, callShots = true), 7).map { it.first }
        assertEquals(List(7) { steps[it % 3] }, cues.map { PatternStep(it.corner, it.shot) }, "the same corner twice is allowed")
        assertTrue(cues.none { it.hasFake })
        assertTrue(play(PatternCues(steps, callShots = false), 7).all { it.first.shot == null })
        assertEquals(steps[1].corner, PatternCues(steps, true).next(CuePosition(null, 4))!!.corner, "a resumed set carries on")
        assertNull(PatternCues(emptyList(), true).next(CuePosition(null, 0)))
    }

    @Test
    fun theConfigPicksTheSource() {
        val pattern = BuiltInPatterns.ALL.first()
        val busy = DrillConfig(pattern = pattern, focusDirection = CourtDirection.BACK_LEFT, fakeCuesEnabled = true)
        assertIs<PatternCues>(cueSourceFor(busy, false, Random(1)))
        assertIs<WeightedCues>(cueSourceFor(busy.copy(pattern = null), false, Random(1)))
        assertEquals(RandomCues::class, cueSourceFor(DrillConfig(), false, Random(1))::class)
        assertTrue(!busy.fakesActive, "no fakes in patterns")
        assertEquals(pattern.corners, busy.activeDirections)
        assertNull(cueSourceFor(DrillConfig(selectedDirections = emptySet()), false, Random(1)).next(CuePosition(null, 0)))
    }
}
