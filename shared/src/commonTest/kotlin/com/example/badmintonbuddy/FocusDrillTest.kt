package com.example.badmintonbuddy

import kotlin.math.abs
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FocusDrillTest {
    private val all = CourtDirection.entries.toList()

    private fun run(picks: Int, focus: CourtDirection?, seed: Int, pool: List<CourtDirection> = all): List<CourtDirection> {
        val random = Random(seed)
        var previous: CourtDirection? = null
        return List(picks) {
            DrillRules.nextDirection(pool, previous, focus, random)!!.also { previous = it }
        }
    }

    @Test
    fun focusCornerGetsAboutFortyPercentOfTenThousandPicks() {
        val focus = CourtDirection.BACK_LEFT
        for (seed in listOf(1, 42, 2026)) {
            val picks = run(10_000, focus, seed)
            val share = picks.count { it == focus } / 10_000f
            assertTrue(abs(share - 0.4f) <= 0.05f, "seed $seed: focus share $share")
            // The other five corners split the remaining ~60% evenly (~12% each).
            all.filter { it != focus }.forEach { corner ->
                val other = picks.count { it == corner } / 10_000f
                assertTrue(abs(other - 0.12f) <= 0.03f, "seed $seed: $corner share $other")
            }
        }
    }

    @Test
    fun neverRepeatsACornerImmediately() {
        listOf(null, CourtDirection.FRONT_LEFT).forEach { focus ->
            run(10_000, focus, seed = 7).zipWithNext().forEach { (a, b) -> assertNotEquals(a, b) }
        }
        // Two corners with a focus: strict alternation, so the focus share is capped at 50%.
        val two = listOf(CourtDirection.FRONT_LEFT, CourtDirection.BACK_RIGHT)
        val picks = run(1_000, CourtDirection.FRONT_LEFT, seed = 3, pool = two)
        picks.zipWithNext().forEach { (a, b) -> assertNotEquals(a, b) }
        assertEquals(500, picks.count { it == CourtDirection.FRONT_LEFT })
    }

    @Test
    fun nullFocusBehavesExactlyAsBefore() {
        // The original drill loop, verbatim apart from the injected random source.
        fun original(pool: List<CourtDirection>, previous: CourtDirection?, random: Random): CourtDirection {
            var trueTarget = pool.random(random)
            while (pool.size > 1 && trueTarget == previous) {
                trueTarget = pool.random(random)
            }
            return trueTarget
        }
        listOf(all, CourtDirection.FOUR_CORNERS.toList(), listOf(CourtDirection.FRONT_LEFT)).forEach { pool ->
            val a = Random(99)
            val b = Random(99)
            var previous: CourtDirection? = null
            repeat(2_000) {
                val expected = original(pool, previous, a)
                val actual = DrillRules.nextDirection(pool, previous, null, b)
                assertEquals(expected, actual)
                previous = actual
            }
        }
    }

    @Test
    fun focusOutsideThePoolIsIgnoredAndAnEmptyPoolPicksNothing() {
        val pool = CourtDirection.FRONT_ONLY.toList()
        val a = Random(5)
        val b = Random(5)
        repeat(100) {
            assertEquals(
                DrillRules.nextDirection(pool, null, null, a),
                DrillRules.nextDirection(pool, null, CourtDirection.BACK_LEFT, b)
            )
        }
        assertNull(DrillRules.nextDirection(emptyList(), null, CourtDirection.BACK_LEFT, Random(1)))
    }

    @Test
    fun defaultConfigsAndPresetsHaveNoFocus() {
        assertNull(DrillConfig().focusDirection)
        assertNull(QUICK_START_DRILL.focusDirection)
    }
}
