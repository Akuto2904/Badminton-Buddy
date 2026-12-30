package com.example.badmintonbuddy

import kotlin.math.abs
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SmartCuesTest {
    private val all = CourtDirection.entries.toList()

    private fun history(vararg medians: Int, reactions: Int = 5, sessions: Int = 3) =
        all.zip(medians.toList()).associate { (corner, median) -> corner to CornerReactionTotal(median, reactions, sessions) }

    private fun picks(source: CueSource, count: Int): List<CourtDirection> {
        var last: CourtDirection? = null
        return List(count) { source.next(CuePosition(last, it))!!.corner.also { corner -> last = corner } }
    }

    @Test
    fun sharesFollowReactionTimes() {
        val shares = assertNotNull(SmartWeights.shares(all, history(400, 400, 400, 400, 400, 600)))
        assertEquals(1.0, shares.values.sum(), 1e-6)
        assertEquals(1.5, shares.getValue(all[5]) / shares.getValue(all[0]), 1e-6)
    }

    @Test
    fun sharesStayBetweenHalfAndTwiceTheEvenShare() {
        val even = 1.0 / 6
        val slow = SmartWeights.shares(all, history(200, 200, 200, 200, 200, 1_500))!!
        assertEquals(2 * even, slow.getValue(all[5]), 1e-6)
        val quick = SmartWeights.shares(all, history(110, 900, 900, 900, 900, 900))!!
        assertEquals(0.5 * even, quick.getValue(all[0]), 1e-6)
        val mixed = SmartWeights.shares(all, history(110, 120, 1_400, 1_500, 300, 1_000))!!
        listOf(slow, quick, mixed).forEach { shares ->
            assertEquals(1.0, shares.values.sum(), 1e-6)
            assertTrue(shares.values.all { it in even / 2 - 1e-6..even * 2 + 1e-6 }, "$shares")
        }
    }

    @Test
    fun withoutEnoughDataItPlaysExactlyLikeRandom() {
        val enough = history(300, 300, 300, 300, 300, 900)
        assertNotNull(SmartWeights.shares(all, enough))
        val lacking = listOf(
            emptyMap(),
            enough - all[2],
            enough + (all[2] to CornerReactionTotal(300, 4, 3))
        )
        lacking.forEach { reactions ->
            assertNull(SmartWeights.shares(all, reactions))
            val smart = SmartCues(all, reactions, fakesEnabled = true, callShots = false, random = Random(3))
            assertEquals(picks(RandomCues(all, true, false, Random(3)), 500), picks(smart, 500))
        }
        assertNotNull(SmartWeights.shares(all - all[2], enough - all[2]), "corners that aren't trained don't matter")
        assertNotNull(SmartWeights.shares(all, history(300, 300, 300, 300, 300, 900, sessions = 1)), "one drill can be enough")
        assertNull(SmartWeights.shares(all.take(2), enough))
    }

    @Test
    fun tenThousandPicksMatchTheSharesWithoutRepeats() {
        val cases = listOf(
            all to history(400, 420, 380, 500, 450, 700),
            all to history(200, 200, 200, 200, 200, 1_500),
            all.take(4) to history(300, 300, 300, 1_400),
            all.take(3) to history(300, 300, 1_400)
        )
        cases.forEachIndexed { seed, (pool, reactions) ->
            val shares = SmartWeights.shares(pool, reactions)!!
            val played = picks(SmartCues(pool, reactions, fakesEnabled = false, callShots = false, random = Random(seed)), 10_000)
            assertTrue(played.zipWithNext().all { (a, b) -> a != b })
            pool.forEach { corner ->
                val share = played.count { it == corner } / 10_000.0
                assertTrue(abs(share - shares.getValue(corner)) < 0.015, "case $seed $corner: $share, wanted ${shares[corner]}")
            }
        }
    }

    @Test
    fun smartAppliesToRandomDrillsOnly() {
        val smart = DrillConfig(smart = true)
        fun source(config: DrillConfig) = cueSourceFor(config, false, Random(1), history(1, 1, 1, 1, 1, 1))
        assertIs<SmartCues>(source(smart))
        assertIs<PatternCues>(source(smart.copy(pattern = BuiltInPatterns.ALL[0])))
        assertIs<WeightedCues>(source(smart.copy(focusDirection = all[0])))
        val cue = SmartCues(all, history(300, 300, 300, 300, 300, 900), fakesEnabled = true, callShots = true, random = Random(2))
        val cues = List(200) { cue.next(CuePosition(null, 0))!! }
        assertTrue(cues.any { it.hasFake } && cues.all { it.shot in ShotType.forCorner(it.corner) })
        cues.filter { it.hasFake }.forEach { assertNotEquals(it.corner, cue.fakeCorner(it)) }
    }
}
