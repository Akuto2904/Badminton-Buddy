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

    private fun speeds(vararg averages: Double, cues: Int = 5) =
        all.zip(averages.toList()).associate { (corner, average) -> corner to CornerSpeed(cues, average) }

    private fun picks(source: CueSource, count: Int): List<CourtDirection> {
        var last: CourtDirection? = null
        return List(count) { source.next(CuePosition(last, it))!!.corner.also { corner -> last = corner } }
    }

    @Test
    fun slowerCornersGetALargerShare() {
        val shares = assertNotNull(SmartWeights.shares(all, speeds(3.0, 3.0, 3.0, 3.0, 3.0, 2.0)))
        assertEquals(1.0, shares.values.sum(), 1e-6)
        assertEquals(1.5, shares.getValue(all[5]) / shares.getValue(all[4]), 1e-6)
        assertEquals(1.25, shares.getValue(all[5]) / shares.getValue(all[0]), 1e-6)
    }

    @Test
    fun cornersAreComparedWithTheOneOpposite() {
        // The middle is a shorter move, so it is slower for everyone.
        val shares = SmartWeights.shares(all, speeds(3.0, 3.0, 1.5, 1.5, 3.0, 3.0))!!
        assertTrue(shares.values.all { abs(it - 1.0 / 6) < 1e-6 }, "$shares")
        // Never getting to either back corner is still worth more calls there.
        val ignored = SmartWeights.shares(all, speeds(3.0, 3.0, 3.0, 3.0, 0.0, 0.0))!!
        assertTrue(ignored.getValue(all[4]) > 1.5 * ignored.getValue(all[0]), "$ignored")
        // Without the corner opposite, the whole pool is all there is to compare with.
        val alone = SmartWeights.shares(listOf(all[0], all[2], all[4]), speeds(3.0, 3.0, 1.5, 1.5, 3.0, 3.0))!!
        assertTrue(alone.getValue(all[2]) > alone.getValue(all[0]))
    }

    @Test
    fun sharesStayBetweenHalfAndTwiceTheEvenShare() {
        val even = 1.0 / 6
        val slow = SmartWeights.shares(all, speeds(4.0, 4.0, 4.0, 4.0, 4.0, 0.0))!!
        assertEquals(2 * even, slow.getValue(all[5]), 1e-6)
        val quick = SmartWeights.shares(all, speeds(15.0, 1.0, 1.0, 1.0, 1.0, 1.0))!!
        assertEquals(0.5 * even, quick.getValue(all[0]), 1e-6)
        val mixed = SmartWeights.shares(all, speeds(12.0, 10.0, 0.4, 0.3, 5.0, 1.0))!!
        listOf(slow, quick, mixed).forEach { shares ->
            assertEquals(1.0, shares.values.sum(), 1e-6)
            assertTrue(shares.values.all { it in even / 2 - 1e-6..even * 2 + 1e-6 }, "$shares")
        }
        val unmoved = SmartWeights.shares(all, speeds(0.0, 0.0, 0.0, 0.0, 0.0, 0.0))!!
        assertTrue(unmoved.values.all { abs(it - even) < 1e-6 })
    }

    @Test
    fun withoutEnoughDataItPlaysExactlyLikeRandom() {
        val enough = speeds(3.0, 3.0, 3.0, 3.0, 3.0, 1.0)
        assertNotNull(SmartWeights.shares(all, enough))
        val lacking = listOf(emptyMap(), enough - all[2], enough + (all[2] to CornerSpeed(4, 3.0)))
        lacking.forEach { speeds ->
            assertNull(SmartWeights.shares(all, speeds))
            val smart = SmartCues(all, speeds, fakesEnabled = true, callShots = false, random = Random(3))
            assertEquals(picks(RandomCues(all, true, false, Random(3)), 500), picks(smart, 500))
        }
        assertNotNull(SmartWeights.shares(all - all[2], enough - all[2]), "corners that aren't trained don't matter")
        assertNull(SmartWeights.shares(all.take(2), enough))
    }

    @Test
    fun cuesWithoutAMoveCountAsZeroSpeed() {
        val drill = CornerSpeed.of(listOf(DirectionSpeed(all[0], 3, 2f, 3f)), mapOf(all[0] to 1, all[1] to 6))
        assertEquals(mapOf(all[0] to CornerSpeed(4, 1.5), all[1] to CornerSpeed(6, 0.0)), drill)
        assertEquals(CornerSpeed(8, 2.25), CornerSpeed.combine(listOf(drill, mapOf(all[0] to CornerSpeed(4, 3.0)))).getValue(all[0]))
    }

    @Test
    fun thisDrillsSpeedsTakeOverOnceEveryCornerHasEnough() {
        val earlier = listOf(speeds(1.0, 3.0, 3.0, 3.0, 3.0, 3.0, cues = 10))
        val started = speeds(3.0, 3.0, 3.0, 3.0, 3.0, 1.0, cues = 2)
        assertEquals(CornerSpeed.combine(earlier + started), SmartWeights.speeds(all, started, earlier))
        val today = speeds(3.0, 3.0, 3.0, 3.0, 3.0, 1.0)
        assertEquals(today, SmartWeights.speeds(all, today, earlier))
    }

    @Test
    fun tenThousandPicksMatchTheSharesWithoutRepeats() {
        val cases = listOf(
            all to speeds(3.0, 2.9, 3.2, 2.5, 2.8, 1.8),
            all to speeds(4.0, 4.0, 4.0, 4.0, 4.0, 0.0),
            all.take(4) to speeds(3.0, 3.0, 3.0, 0.5),
            all.take(3) to speeds(3.0, 3.0, 0.5)
        )
        cases.forEachIndexed { seed, (pool, speeds) ->
            val shares = SmartWeights.shares(pool, speeds)!!
            val played = picks(SmartCues(pool, speeds, fakesEnabled = false, callShots = false, random = Random(seed)), 10_000)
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
        fun source(config: DrillConfig) = cueSourceFor(config, false, Random(1), speeds(1.0, 1.0, 1.0, 1.0, 1.0, 1.0))
        assertIs<SmartCues>(source(smart))
        assertIs<PatternCues>(source(smart.copy(pattern = BuiltInPatterns.ALL[0])))
        assertIs<WeightedCues>(source(smart.copy(focusDirection = all[0])))
        val cue = SmartCues(all, speeds(3.0, 3.0, 3.0, 3.0, 3.0, 1.0), fakesEnabled = true, callShots = true, random = Random(2))
        val cues = List(200) { cue.next(CuePosition(null, 0))!! }
        assertTrue(cues.any { it.hasFake } && cues.all { it.shot in ShotType.forCorner(it.corner) })
        cues.filter { it.hasFake }.forEach { assertNotEquals(it.corner, cue.fakeCorner(it)) }
    }
}
