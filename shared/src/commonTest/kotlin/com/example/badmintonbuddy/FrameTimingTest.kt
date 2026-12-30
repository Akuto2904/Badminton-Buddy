package com.example.badmintonbuddy

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FrameTimingTest {
    /** The frame the player shows for a seek: the first one at or after it. */
    private fun List<Long>.shownFor(seekMs: Long): Long = firstOrNull { it >= seekMs * 1000 } ?: last()
    private fun constantRate(fps: Float, frames: Int) = List(frames) { (it * 1_000_000.0 / fps).toLong() }

    @Test
    fun frameRatesOutsideWhatAVideoCanHaveFallBackTo30() {
        assertEquals(59.94f, FrameTiming.cleanFrameRate(59.94f))
        listOf(null, 0f, -1f, Float.NaN, Float.POSITIVE_INFINITY, 5000f).forEach {
            assertEquals(30f, FrameTiming.cleanFrameRate(it), "for $it")
        }
        assertEquals(33_333, FrameTiming.frameDurationUs(30f))
        assertEquals(4_167, FrameTiming.frameDurationUs(240f))
    }

    @Test
    fun steppingVisitsEveryFrameInBothDirectionsAtCommonRates() {
        for (fps in listOf(24f, 25f, 29.97f, 30f, 50f, 59.94f, 60f, 120f, 240f)) {
            val frames = constantRate(fps, 100)
            val duration = FrameTiming.frameDurationUs(fps)
            for (i in 0 until 99) {
                assertEquals(frames[i + 1], frames.shownFor(FrameTiming.nextFrameSeekMs(frames[i], duration)), "$fps fps, after frame $i")
                assertEquals(frames[i], frames.shownFor(FrameTiming.previousFrameSeekMs(frames[i + 1], duration)), "$fps fps, before frame ${i + 1}")
            }
            assertEquals(frames[0], frames.shownFor(FrameTiming.previousFrameSeekMs(frames[0], duration)))
        }
    }

    @Test
    fun nextFrameIsRightEvenWhenTheClipHasAGap() {
        // Phone cameras skip frames in low light, so gaps vary.
        val frames = listOf(0L, 33_300, 66_700, 166_000, 199_900)
        assertEquals(166_000, frames.shownFor(FrameTiming.nextFrameSeekMs(66_700, 33_333)))
    }

    @Test
    fun savedTimestampsReopenOnTheSameFrame() {
        for (fps in listOf(29.97f, 60f, 240f)) {
            val frames = constantRate(fps, 200)
            frames.forEach { assertEquals(it, frames.shownFor(FrameTiming.seekMsNearest(it, FrameTiming.frameDurationUs(fps)))) }
        }
    }

    @Test
    fun seekingToTheEndLandsOnTheLastFrame() {
        val frames = constantRate(30f, 90)
        assertEquals(frames.last(), frames.shownFor(FrameTiming.lastFrameSeekMs(3_000_000, 33_333)))
        assertEquals(0, FrameTiming.lastFrameSeekMs(0, 33_333))
    }

    @Test
    fun sameFrameMeansWithinHalfAFrame() {
        assertTrue(FrameTiming.sameFrame(100_000, 116_000, 33_333))
        assertFalse(FrameTiming.sameFrame(100_000, 117_000, 33_333))
        assertFalse(FrameTiming.sameFrame(100_000, 133_333, 33_333))
    }

    @Test
    fun timesAndFrameNumbersRead() {
        assertEquals("0:00.000", FrameTiming.formatTime(-5))
        assertEquals("0:01.233", FrameTiming.formatTime(1_233_900))
        assertEquals("2:05.040", FrameTiming.formatTime(125_040_000))
        assertEquals("1.2 seconds", FrameTiming.spokenTime(1_233_000))
        assertEquals("1 minute 0.0 seconds", FrameTiming.spokenTime(59_990_000))
        assertEquals("2 minutes 5.0 seconds", FrameTiming.spokenTime(125_040_000))
        assertEquals(1, FrameTiming.frameNumber(0, 30f))
        assertEquals(37, FrameTiming.frameNumber(1_200_000, 30f))
    }

    @Test
    fun speedsAreTheFourAskedFor() {
        assertEquals(listOf(0.1f, 0.25f, 0.5f, 1f), ClipSpeed.entries.map { it.factor })
    }

    @Test
    fun fineScrubMovesOneFramePerNotch() {
        assertEquals(0, FrameTiming.framesForDrag(13f, 14f))
        assertEquals(1, FrameTiming.framesForDrag(14f, 14f))
        assertEquals(-3, FrameTiming.framesForDrag(-45f, 14f))
        assertEquals(0, FrameTiming.framesForDrag(45f, 0f))
    }

    @Test
    fun strugglingNeedsMoreThanAQuarterOfFramesDropped() {
        assertTrue(FrameTiming.isStruggling(droppedFrames = 50, elapsedMs = 3000, fps = 60f, speed = 1f))
        assertFalse(FrameTiming.isStruggling(droppedFrames = 40, elapsedMs = 3000, fps = 60f, speed = 1f))
        // In slow motion fewer frames are due, so fewer drops matter.
        assertTrue(FrameTiming.isStruggling(droppedFrames = 10, elapsedMs = 3000, fps = 60f, speed = 0.1f))
        assertFalse(FrameTiming.isStruggling(droppedFrames = 5, elapsedMs = 0, fps = 60f, speed = 1f))
    }

    // ---------- stepping from taps ----------

    private val fps = 30f
    private val duration = FrameTiming.frameDurationUs(fps)
    private val frames = constantRate(fps, 90)

    @Test
    fun quickTapsBeforeTheFrameArrivesAllCount() {
        val stepper = FrameStepper(duration)
        stepper.onFrame(frames[10])
        val seeks = List(5) { stepper.step(forward = true, durationUs = 3_000_000) }
        assertEquals(frames[15], frames.shownFor(seeks.last()))
        // A late frame from an earlier tap doesn't lose the later ones.
        stepper.onFrame(frames[12])
        assertEquals(frames[16], frames.shownFor(stepper.step(forward = true, durationUs = 3_000_000)))
        repeat(6) { stepper.step(forward = false, durationUs = 3_000_000) }
        stepper.onFrame(frames[10])
        assertEquals(frames[9], frames.shownFor(stepper.step(forward = false, durationUs = 3_000_000)))
    }

    @Test
    fun steppingStopsAtBothEnds() {
        val stepper = FrameStepper(duration)
        stepper.onFrame(0)
        repeat(3) { assertEquals(0, stepper.step(forward = false, durationUs = 3_000_000)) }
        assertEquals(frames[1], frames.shownFor(stepper.step(forward = true, durationUs = 3_000_000)))

        stepper.onFrame(frames.last())
        stepper.onSettled()
        repeat(3) { assertEquals(frames.last(), frames.shownFor(stepper.step(forward = true, durationUs = 3_000_000))) }
        assertEquals(frames[88], frames.shownFor(stepper.step(forward = false, durationUs = 3_000_000)))
    }

    // ---------- A–B loop ----------

    @Test
    fun loopRunsOnlyOnceBothEndsAreSet() {
        val start = LoopRange().withStart(1000)
        assertFalse(start.isActive)
        assertNull(start.restartFrom(9999))
        val loop = start.withEnd(5000)
        assertNull(loop.restartFrom(4999))
        assertEquals(1000, loop.restartFrom(5000))
        assertEquals(1000, loop.restartFrom(4000, ended = true))
    }

    @Test
    fun loopEndsCanBeSetInEitherOrder() {
        assertEquals(LoopRange(1000, 5000), LoopRange().withEnd(5000).withStart(1000))
        assertEquals(LoopRange(1000, 5000), LoopRange().withStart(5000).withEnd(1000))
        assertEquals(LoopRange(6000, null), LoopRange(1000, 5000).withStart(6000))
        assertEquals(LoopRange(1000, null), LoopRange(1000, null).withEnd(1000))
    }
}
