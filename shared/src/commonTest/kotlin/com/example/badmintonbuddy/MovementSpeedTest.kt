package com.example.badmintonbuddy

import kotlin.math.PI
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class MovementSpeedTest {
    private fun assertNear(expected: Float, actual: Float, tolerance: Float = 0.05f) =
        assertTrue(abs(expected - actual) <= tolerance, "expected ~$expected but was $actual")

    @Test
    fun estimatorIntegratesAccelerationIntoSpeed() {
        val estimator = MovementSpeedEstimator(leakPerSecond = 0f)
        var t = 0L
        estimator.onSample(0f, 0f, 0f, t)
        // 5 m/s² for 0.4 s ≈ 2 m/s
        repeat(20) { t += 20; estimator.onSample(5f, 0f, 0f, t) }
        assertNear(2f, estimator.speed())
    }

    @Test
    fun estimatorResetsToZeroWhenPhoneIsStill() {
        val estimator = MovementSpeedEstimator()
        var t = 0L
        estimator.onSample(0f, 0f, 0f, t)
        repeat(20) { t += 20; estimator.onSample(5f, 0f, 0f, t) }
        assertTrue(estimator.speed() > 1f)
        var last = 1f
        repeat(15) { t += 20; last = estimator.onSample(0f, 0f, 0f, t) }
        assertEquals(0f, last)
    }

    @Test
    fun estimatorSkipsSensorGapsAndClampsToHumanMaximum() {
        val estimator = MovementSpeedEstimator(leakPerSecond = 0f)
        estimator.onSample(0f, 0f, 0f, 0L)
        estimator.onSample(50f, 0f, 0f, 5_000L) // 5 s gap: ignored
        assertEquals(0f, estimator.speed())
        var t = 5_000L
        repeat(50) { t += 20; estimator.onSample(50f, 0f, 0f, t) } // would reach 50 m/s
        assertNear(20f, estimator.speed(), 0.001f)
    }

    @Test
    fun defaultCapIsTwentyMetresPerSecond() {
        assertEquals(20f, MovementSpeedEstimator.DEFAULT_MAX_SPEED_MS)
    }

    @Test
    fun estimatorNoLongerClampsAtEightMetresPerSecond() {
        val estimator = MovementSpeedEstimator(leakPerSecond = 0f)
        var t = 0L
        estimator.onSample(0f, 0f, 0f, t)
        // 50 m/s² for 0.24 s ≈ 12 m/s: above the old 8 m/s cap, below the new 20 m/s cap
        repeat(12) { t += 20; estimator.onSample(50f, 0f, 0f, t) }
        assertNear(12f, estimator.speed())
        assertTrue(estimator.speed() > 8f)
    }

    @Test
    fun trackerKeepsPeaksAboveEightMetresPerSecond() {
        val tracker = MovementSpeedTracker()
        tracker.onCue(CourtDirection.BACK_LEFT)
        tracker.onSpeed(15f)
        tracker.closeWindow()
        assertEquals(15f, tracker.summary().topMs)
    }

    @Test
    fun gravityFilterRemovesSteadyGravity() {
        val filter = GravityFilter()
        var t = 0L
        var linear = Triple(0f, 0f, 0f)
        repeat(200) { t += 20; linear = filter.linear(0f, 0f, 9.81f, t) }
        assertNear(0f, linear.third, 0.01f)
    }

    @Test
    fun trackerAttributesPeaksToCuedDirectionsAndIgnoresFakes() {
        val tracker = MovementSpeedTracker()
        tracker.onCue(CourtDirection.FRONT_LEFT)
        listOf(1f, 2.5f, 1.5f).forEach(tracker::onSpeed)
        tracker.onCue(null) // fake cue
        tracker.onSpeed(6f)
        tracker.onSpeed(0f)
        tracker.onCue(CourtDirection.FRONT_LEFT)
        tracker.onSpeed(1.5f)
        tracker.onSpeed(0f)
        tracker.onCue(CourtDirection.BACK_RIGHT)
        tracker.onSpeed(3f)
        tracker.closeWindow()

        val summary = tracker.summary()
        assertEquals(3, summary.moves)
        assertNear(7f / 3f, summary.averageMs)
        assertEquals(3f, summary.topMs)
        val frontLeft = summary.perDirection.first { it.direction == CourtDirection.FRONT_LEFT }
        assertEquals(2, frontLeft.moves)
        assertNear(2f, frontLeft.averageMs)
        assertEquals(2.5f, frontLeft.topMs)
        assertEquals(listOf(CourtDirection.FRONT_LEFT, CourtDirection.BACK_RIGHT), summary.perDirection.map { it.direction })
    }

    @Test
    fun leftoverSpeedIsNotCreditedToTheNextCorner() {
        val tracker = MovementSpeedTracker()
        tracker.onCue(CourtDirection.FRONT_LEFT)
        listOf(0f, 3f, 2.5f).forEach(tracker::onSpeed)
        tracker.onCue(CourtDirection.MIDDLE_RIGHT) // stood still; the estimate is only fading out
        listOf(2.4f, 2f, 1.5f, 1.6f, 1f).forEach(tracker::onSpeed)
        tracker.closeWindow()
        assertEquals(listOf(CourtDirection.FRONT_LEFT), tracker.summary().perDirection.map { it.direction })
        assertEquals(500L, MovementSpeedTracker.carryOverMillis(2_000))
        assertEquals(300L, MovementSpeedTracker.carryOverMillis(600), "leaves room for the move at a fast pace")
    }

    /** The phone is shaken in the hand for left-side calls only, and kept still for middle right. */
    @Test
    fun aCornerThePlayerNeverMovedForHasNoFigures() {
        val left = CourtDirection.entries.filter { it.col == 0 }
        val cues = List(40) { if (it % 4 == 3) CourtDirection.MIDDLE_RIGHT else left[it % 4] }
        val first = 1_000L
        for (interval in listOf(1_000L, 2_000L, 3_000L)) for (stop in listOf(-200L, 0L, 300L)) for (handTremor in listOf(0.2f, 0.8f)) {
            val estimator = MovementSpeedEstimator()
            val speeds = MovementSpeedTracker()
            val reactions = ReactionTracker()
            val random = Random(1)
            // Each shake starts 350 ms after its call and ends [stop] ms after the next one.
            fun shaking(t: Long) = cues.indices.any { i ->
                cues[i] != CourtDirection.MIDDLE_RIGHT && t in first + i * interval + 350..first + (i + 1) * interval + stop
            }
            for (t in 0L..first + cues.size * interval step 20) {
                val i = ((t - first) / interval).toInt()
                if (t >= first && (t - first) % interval == 0L && i < cues.size) {
                    speeds.onCue(cues[i], if (reactions.settled) t else t + MovementSpeedTracker.carryOverMillis(interval))
                    reactions.onCue(cues[i], t, interval)
                }
                fun tremor() = (random.nextFloat() - 0.5f) * 2 * handTremor
                val x = tremor() + if (shaking(t)) 15f * sin(2 * PI * 3 * t / 1_000).toFloat() else 0f
                val y = tremor()
                val z = tremor()
                speeds.onSpeed(estimator.onSample(x, y, z, t), t)
                reactions.onSample(sqrt(x * x + y * y + z * z), t)
            }
            speeds.closeWindow()
            val case = "every $interval ms, shaking until $stop ms after the next call, tremor $handTremor"
            assertEquals(left, speeds.summary().perDirection.map { it.direction }, case)
            assertTrue(speeds.summary().perDirection.all { it.moves == 10 }, case)
            assertEquals(mapOf(CourtDirection.MIDDLE_RIGHT to 10), speeds.summary().still, case)
            assertTrue(reactions.summary()!!.perCorner.none { it.direction == CourtDirection.MIDDLE_RIGHT }, case)
        }
    }

    @Test
    fun trackerSkipsMovesBelowMinimumSpeed() {
        val tracker = MovementSpeedTracker(minMoveSpeedMs = 0.3f)
        tracker.onCue(CourtDirection.MIDDLE_LEFT)
        tracker.onSpeed(0.1f)
        tracker.closeWindow()
        assertFalse(tracker.summary().hasData)
    }

    @Test
    fun stationaryAndBelowThresholdWindowsDoNotChangeTheAverage() {
        val tracker = MovementSpeedTracker()
        tracker.onCue(CourtDirection.FRONT_LEFT)
        listOf(0f, 0f, 2f, 0f).forEach(tracker::onSpeed) // pauses inside a move don't lower its peak
        tracker.onCue(CourtDirection.FRONT_RIGHT)
        tracker.onSpeed(0f) // waited the whole cue: peak 0
        tracker.onCue(CourtDirection.BACK_LEFT)
        tracker.onSpeed(0.2f) // below threshold
        tracker.onSpeed(0f)
        tracker.onCue(CourtDirection.BACK_RIGHT)
        tracker.onSpeed(4f)
        tracker.closeWindow()

        val summary = tracker.summary()
        assertEquals(2, summary.moves)
        assertNear(3f, summary.averageMs)
        assertEquals(
            listOf(CourtDirection.FRONT_LEFT, CourtDirection.BACK_RIGHT),
            summary.perDirection.map { it.direction },
            "directions with only zero/below-threshold windows get no row"
        )
    }

    @Test
    fun cuesWithoutAMoveAreCountedPerCorner() {
        val tracker = MovementSpeedTracker()
        repeat(3) {
            tracker.onCue(CourtDirection.MIDDLE_RIGHT)
            tracker.onSpeed(0.1f)
        }
        tracker.onCue(CourtDirection.FRONT_LEFT)
        tracker.onSpeed(2f)
        tracker.onSpeed(0f)
        tracker.onCue(CourtDirection.BACK_LEFT) // no samples at all: can't tell
        tracker.onCue(CourtDirection.BACK_RIGHT)
        tracker.onSpeed(0f)
        tracker.closeWindow(cutShort = true) // paused before there was time to move
        val summary = tracker.summary()
        assertEquals(mapOf(CourtDirection.MIDDLE_RIGHT to 3), summary.still)
        assertEquals(1, summary.moves)
        tracker.reset()
        assertTrue(tracker.summary().still.isEmpty())
    }

    @Test
    fun allZeroSessionReportsNoAverage() {
        val tracker = MovementSpeedTracker()
        CourtDirection.entries.forEach { direction ->
            tracker.onCue(direction)
            repeat(10) { tracker.onSpeed(0f) }
        }
        tracker.closeWindow()
        val summary = tracker.summary()
        assertFalse(summary.hasData)
        assertEquals(0, summary.moves)
        assertTrue(summary.perDirection.isEmpty())
    }

    @Test
    fun speedFormatsToOneDecimal() {
        assertEquals("2.4 m/s", formatSpeed(2.36f))
        assertEquals("0.0 m/s", formatSpeed(-1f))
        assertEquals("10.0 m/s", formatSpeed(9.96f))
    }
}
