package com.example.badmintonbuddy

import androidx.compose.ui.graphics.ImageBitmap
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class ClipSyncTest {
    // First clip: hit at 2 s of 5. Second: hit at 0.5 s of 3.
    private val plan = SyncPlan(2_000_000, 500_000, 5_000_000, 3_000_000)

    @Test
    fun timelineCoversOnlyWhatBothClipsHave() {
        assertEquals(-500_000, plan.startUs)
        assertEquals(2_500_000, plan.endUs)
        assertEquals(3_000_000, plan.lengthUs)
    }

    @Test
    fun zeroIsTheHitInBothClips() {
        assertEquals(2_000_000, plan.firstAt(0))
        assertEquals(500_000, plan.secondAt(0))
        assertEquals(1_500_000, plan.firstAt(-9_000_000))
        assertEquals(0, plan.secondAt(-9_000_000))
        assertEquals(4_500_000, plan.firstAt(9_000_000))
        assertEquals(3_000_000, plan.secondAt(9_000_000))
    }

    @Test
    fun syncPointsAtTheVeryStartOrEndStillGiveAValidTimeline() {
        val opposite = SyncPlan(0, 3_000_000, 5_000_000, 3_000_000)
        assertEquals(0, opposite.startUs)
        assertEquals(0, opposite.endUs)
    }

    @Test
    fun driftIsMeasuredFromTheSyncPoints() {
        assertEquals(0, plan.driftUs(3_000_000, 1_500_000))
        assertEquals(40_000, plan.driftUs(3_000_000, 1_540_000))
        assertEquals(-40_000, plan.driftUs(3_000_000, 1_460_000))
    }

    @Test
    fun smallDriftIsNudgedAndLargeDriftRealigned() {
        assertEquals(DriftFix.PlayAt(1f), DriftRules.fix(16_000, 1f, 33_333))
        assertTrue(assertIs<DriftFix.PlayAt>(DriftRules.fix(50_000, 1f, 33_333)).speed in 0.9f..0.99f)
        assertTrue(assertIs<DriftFix.PlayAt>(DriftRules.fix(-50_000, 1f, 33_333)).speed in 1.01f..1.1f)
        assertEquals(DriftFix.Realign, DriftRules.fix(400_000, 1f, 33_333))
        // Slow motion closes gaps more slowly, so it realigns sooner; the nudge stays in proportion.
        assertEquals(DriftFix.Realign, DriftRules.fix(60_000, 0.1f, 33_333))
        assertTrue(assertIs<DriftFix.PlayAt>(DriftRules.fix(20_000, 0.1f, 33_333)).speed in 0.0899f..0.0999f)
    }

    // ---------- playback, with simulated players ----------

    /** Runs at [rate] × the asked speed; a seek settles after [seekTicks] ticks. */
    private class FakePlayer(
        override val durationUs: Long,
        private val rate: Double = 1.0,
        private val seekTicks: Int = 2,
        override val frameRate: Float = 30f
    ) : ClipPlayer {
        var position = 0.0
        private var factor = 1f
        private var unsettledFor = 0
        override val ready = true
        override var error: String? = null
        override val decoderFailed get() = error != null
        private var wantsToPlay = false
        override val ended get() = position >= durationUs
        override val playing get() = wantsToPlay && !ended
        override val settled get() = unsettledFor == 0
        override val frameUs get() = position.toLong()
        override val aspect = 1.78f
        override val struggling = false
        fun advance(us: Long) {
            if (unsettledFor > 0) unsettledFor--
            else if (playing) position = minOf(position + us * factor * rate, durationUs.toDouble())
        }
        fun stall(ticks: Int) { unsettledFor = ticks }
        override fun positionUs() = position.toLong()
        override fun play() { wantsToPlay = true }
        override fun pause() { wantsToPlay = false }
        override fun seekTo(us: Long) { position = us.toDouble(); unsettledFor = maxOf(unsettledFor, seekTicks) }
        override fun step(forward: Boolean) = seekTo(positionUs() + if (forward) frameDurationUs else -frameDurationUs)
        override fun setSpeed(speed: Float) { factor = speed }
        override fun beginScrub() = Unit
        override fun endScrub() = Unit
        override fun captureFrame(): ImageBitmap? = null
    }

    private val tickUs = 16_667L
    private fun run(playback: ComparePlayback, ticks: Int, vararg players: FakePlayer, each: () -> Unit = {}) = repeat(ticks) {
        players.forEach { it.advance(tickUs) }
        playback.tick()
        each()
    }

    @Test
    fun clipsStayLockedWhenOnePhoneClockRunsFast() {
        for (speed in ClipSpeed.entries) {
            val a = FakePlayer(5_000_000)
            val b = FakePlayer(3_000_000, rate = 1.02, seekTicks = 7)
            val playback = PairedPlayback(a, b, plan)
            playback.changeSpeed(speed.factor)
            playback.seekTo(plan.startUs)
            playback.play()
            run(playback, 170, a, b) {
                val drift = abs(plan.driftUs(a.positionUs(), b.positionUs()))
                assertTrue(drift <= 33_333, "drift $drift at ${speed.label}")
            }
            assertTrue(playback.timelineUs > plan.startUs, "moved at ${speed.label}")
        }
    }

    @Test
    fun neitherClipStartsUntilBothAreReady() {
        val a = FakePlayer(5_000_000, seekTicks = 1)
        val b = FakePlayer(3_000_000, seekTicks = 20)
        val playback = PairedPlayback(a, b, plan)
        playback.play()
        run(playback, 15, a, b)
        assertFalse(a.playing)
        assertEquals(2_000_000, a.positionUs())
        run(playback, 10, a, b)
        assertTrue(a.playing && b.playing)
    }

    @Test
    fun aStallInOneClipHoldsTheOther() {
        val a = FakePlayer(5_000_000)
        val b = FakePlayer(3_000_000)
        val playback = PairedPlayback(a, b, plan)
        playback.play()
        run(playback, 30, a, b)
        b.stall(30)
        run(playback, 5, a, b)
        assertFalse(a.playing)
        run(playback, 60, a, b)
        assertTrue(a.playing && b.playing)
        assertTrue(abs(plan.driftUs(a.positionUs(), b.positionUs())) <= 33_333)
    }

    @Test
    fun aPhoneThatKeepsStallingIsReportedAndOneStallIsNot() {
        val a = FakePlayer(60_000_000)
        val b = FakePlayer(60_000_000)
        val playback = PairedPlayback(a, b, SyncPlan(0, 0, a.durationUs, b.durationUs))
        playback.play()
        repeat(4) {
            b.stall(5)
            run(playback, 200, a, b)
        }
        assertFalse(playback.struggling, "stalls seconds apart")
        repeat(4) {
            b.stall(5)
            run(playback, 20, a, b)
        }
        assertTrue(playback.struggling, "stalls close together")
    }

    @Test
    fun pausingAndSteppingKeepBothOnTheSameMoment() {
        val a = FakePlayer(5_000_000)
        val b = FakePlayer(3_000_000, rate = 1.05, frameRate = 60f)
        val playback = PairedPlayback(a, b, plan)
        playback.play()
        run(playback, 40, a, b)
        playback.pause()
        assertFalse(playback.playing || a.playing || b.playing)
        assertEquals(0, plan.driftUs(a.positionUs(), b.positionUs()))
        val before = playback.timelineUs
        playback.step(forward = true)
        assertEquals(before + 16_667, playback.timelineUs, "steps by the finer frame rate")
        assertEquals(0, plan.driftUs(a.positionUs(), b.positionUs()))
    }

    @Test
    fun repeatRestartsAndWithoutItPlaybackStopsAtTheEnd() {
        val a = FakePlayer(5_000_000)
        val b = FakePlayer(3_000_000)
        val playback = PairedPlayback(a, b, plan)
        playback.seekTo(2_400_000)
        playback.play()
        run(playback, 30, a, b)
        assertTrue(playback.playing)
        assertTrue(playback.timelineUs < 0, "back at the start")

        playback.repeat = false
        playback.seekTo(2_400_000)
        run(playback, 30, a, b)
        assertFalse(playback.playing || a.playing || b.playing)
        assertEquals(plan.endUs, playback.timelineUs)
    }

    @Test
    fun aPlayerPausedFromOutsideStopsTheComparison() {
        val a = FakePlayer(5_000_000)
        val b = FakePlayer(3_000_000)
        val playback = PairedPlayback(a, b, plan)
        playback.play()
        run(playback, 10, a, b)
        a.pause()
        b.pause()
        run(playback, 10, a, b)
        assertFalse(playback.playing || a.playing || b.playing)
    }

    @Test
    fun aFailedPlayerStopsTheComparison() {
        val a = FakePlayer(5_000_000)
        val b = FakePlayer(3_000_000)
        val playback = PairedPlayback(a, b, plan)
        playback.play()
        run(playback, 10, a, b)
        b.error = "This phone couldn't decode the video."
        run(playback, 1, a, b)
        assertFalse(playback.playing || a.playing)
    }

    @Test
    fun fallbackPlaysTheSameStretchOfEachClipInTurn() {
        val playback = SequentialPlayback(plan)
        val a = FakePlayer(5_000_000)
        playback.show(a)
        playback.onLoaded()
        assertEquals(2_000_000, a.positionUs())
        playback.seekTo(2_400_000)
        playback.play()
        run(playback, 20, a)
        assertFalse(playback.showingFirst, "moves on to the second clip")
        assertTrue(playback.playing)
        assertFalse(a.playing)

        val b = FakePlayer(3_000_000)
        playback.show(b)
        run(playback, 2, b)
        assertEquals(0, b.positionUs(), "starts the second clip at the same moment")
        run(playback, 30, b)
        assertTrue(b.playing)
        playback.pause()
        assertEquals(plan.timelineOfSecond(b.positionUs()), playback.timelineUs)

        playback.repeat = false
        playback.seekTo(2_400_000)
        playback.play()
        run(playback, 30, b)
        assertFalse(playback.playing)
        assertFalse(playback.showingFirst)
    }

    @Test
    fun fallbackShowsTheSameMomentWhenTheUserSwitchesClip() {
        val playback = SequentialPlayback(plan)
        playback.show(FakePlayer(5_000_000))
        playback.seekTo(700_000)
        playback.showClip(first = false)
        val b = FakePlayer(3_000_000)
        playback.show(b)
        playback.onLoaded()
        assertEquals(1_200_000, b.positionUs())
    }

    @Test
    fun placeOnTheTimelineReadsRelativeToTheSyncPoint() {
        assertEquals("0:00.400 before the sync point", fromSyncPoint(-400_000, FrameTiming::formatTime))
        assertEquals("At the sync point", fromSyncPoint(0, FrameTiming::formatTime))
        assertEquals("1.5 seconds after the sync point", fromSyncPoint(1_500_000, FrameTiming::spokenTime))
    }
}
