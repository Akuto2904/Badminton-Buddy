package com.example.badmintonbuddy

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ReactionTimeTest {
    private val corner = CourtDirection.BACK_LEFT

    /** Feeds 50 Hz samples over [range]; [strength] gives the acceleration at each time. */
    private fun ReactionTracker.feed(range: LongRange, step: Long = 20, strength: (Long) -> Float = { STILL }) {
        for (t in range step step) onSample(strength(t), t)
    }

    /** One cue at 1000 ms with 2 s to the next, after a second of standing still. */
    private fun oneCue(step: Long = 20, until: Long = 3_000, strength: (Long) -> Float): ReactionSummary {
        val tracker = ReactionTracker()
        tracker.onCue(corner, 1_000, 2_000)
        tracker.feed(0L..until, step, strength)
        tracker.close(until)
        return tracker.summary()!!
    }

    private fun counts(s: ReactionSummary) = listOf(s.valid, s.anticipated, s.missed)

    @Test
    fun aCleanReactionIsTimedFromTheCueToTheFirstStrongSample() {
        val result = oneCue { if (it in 1_360..1_700) MOVE else STILL }
        assertEquals(listOf(1, 0, 0), counts(result))
        assertEquals(360, result.medianMs)
        assertEquals(360, result.bestMs)
        assertEquals(listOf(CornerReaction(corner, 1, 360)), result.perCorner)
    }

    @Test
    fun movingWithin100MsIsAnticipation() {
        assertEquals(listOf(0, 1, 0), counts(oneCue { if (it in 1_080..1_400) MOVE else STILL }))
        assertEquals(listOf(1, 0, 0), counts(oneCue { if (it in 1_100..1_400) MOVE else STILL }), "100 ms is a reaction")
        assertEquals(listOf(0, 1, 0), counts(oneCue { if (it in 980..1_400) MOVE else STILL }), "began just before the cue")
    }

    @Test
    fun noMovementInTheWindowIsAMiss() {
        assertEquals(listOf(0, 0, 1), counts(oneCue { STILL }))
        assertEquals(listOf(0, 0, 1), counts(oneCue { if (it >= 2_520) MOVE else STILL }), "after 1500 ms")
        assertEquals(listOf(1, 0, 0), counts(oneCue { if (it >= 2_500) MOVE else STILL }), "exactly 1500 ms")
        assertNull(oneCue { STILL }.medianMs)
    }

    @Test
    fun theWindowEndsWithAShortInterval() {
        val tracker = ReactionTracker()
        tracker.onCue(corner, 1_000, 600)
        tracker.feed(0L..2_000L) { if (it >= 1_640) MOVE else STILL }
        assertEquals(listOf(0, 0, 1), counts(tracker.summary()!!))
    }

    @Test
    fun shortSpikesAreIgnored() {
        val spiky = oneCue { if (it == 1_200L || it == 1_300L || it in 1_500..1_800) MOVE else STILL }
        assertEquals(500, spiky.medianMs)
        assertEquals(listOf(0, 0, 1), counts(oneCue { if (it > 1_000 && it % 100 == 0L) MOVE else STILL }))
        // A 10 ms knock on a 200 Hz sensor is several samples, but still a knock.
        assertEquals(listOf(0, 0, 1), counts(oneCue(step = 5) { if (it in 1_200..1_210) MOVE else STILL }))
        assertEquals(200, oneCue(step = 5) { if (it in 1_200..1_600) MOVE else STILL }.medianMs)
    }

    @Test
    fun cuesWithMissingSamplesAreNotCounted() {
        fun withGap(gap: LongRange, moveFrom: Long): ReactionSummary {
            val tracker = ReactionTracker()
            tracker.onCue(corner, 1_000, 2_000)
            for (t in 0L..3_000L step 20) if (t !in gap) tracker.onSample(if (t >= moveFrom) MOVE else STILL, t)
            return tracker.summary()!!
        }
        assertEquals(listOf(0, 0, 0), counts(withGap(1_100L..1_300L, moveFrom = 1_600)), "gap before the move")
        assertEquals(listOf(0, 0, 0), counts(withGap(1_100L..1_300L, moveFrom = 9_999)), "gap and no move")
        assertEquals(listOf(0, 0, 0), counts(withGap(900L..1_050L, moveFrom = 1_400)), "gap over the cue")
        assertEquals(400, withGap(1_100L..1_160L, moveFrom = 1_400).medianMs, "one or two lost samples are fine")
        assertEquals(400, withGap(1_600L..2_000L, moveFrom = 1_400).medianMs, "gap after the reaction")
        assertNull(ReactionTracker().also { it.onCue(corner, 0, 2_000); it.close(2_000) }.summary(), "no samples at all")
    }

    @Test
    fun aPlayerStillMovingAtTheCueIsNotJudged() {
        // Runs through the cue, stops at the corner, then pushes back: that push isn't a reaction.
        val result = oneCue { if (it in 700..1_500 || it in 1_800..2_100) MOVE else STILL }
        assertEquals(listOf(0, 0, 0), counts(result))
    }

    @Test
    fun aCueCutShortIsNotAMiss() {
        assertEquals(listOf(0, 0, 0), counts(oneCue(until = 1_900) { STILL }))
        assertEquals(1, oneCue(until = 1_900) { if (it >= 1_400) MOVE else STILL }.valid)
    }

    @Test
    fun lateSamplesStillBelongToTheCueTheyWereTakenIn() {
        val tracker = ReactionTracker()
        tracker.onCue(corner, 1_000, 600)
        tracker.feed(0L..1_480L)
        // The next cue is shown before these samples from the first one arrive.
        tracker.onCue(CourtDirection.FRONT_LEFT, 1_600, 600)
        tracker.feed(1_500L..2_200L) { if (it in 1_520..1_700) MOVE else STILL }
        assertEquals(listOf(CornerReaction(corner, 1, 520)), tracker.summary()!!.perCorner)
    }

    @Test
    fun startingDuringAFakeCountsAsFooled() {
        fun fake(strength: (Long) -> Float): ReactionSummary {
            val tracker = ReactionTracker()
            tracker.onFake(1_000)
            tracker.onCue(corner, 1_400, 1_600)
            tracker.feed(0L..3_000L, strength = strength)
            tracker.close(3_000)
            return tracker.summary()!!
        }
        val fooled = fake { if (it in 1_300..1_600) MOVE else STILL }
        assertEquals(1 to 1, fooled.fakesShown to fooled.fakesFooled)
        assertEquals(listOf(0, 0, 0), counts(fooled), "already moving when the real cue came")
        assertEquals("Fake cues: fooled 1 of 1", fakeCueResult(fooled))

        val waited = fake { if (it in 1_800..2_100) MOVE else STILL }
        assertEquals(1 to 0, waited.fakesShown to waited.fakesFooled)
        assertEquals(400, waited.medianMs)

        val straddling = fake { if (it in 1_380..1_600) MOVE else STILL }
        assertEquals(1, straddling.fakesFooled, "began in the fake, confirmed after it")
        assertEquals(listOf(0, 0, 0), counts(straddling))

        assertEquals(0, fake { if (it in 700..1_350) MOVE else STILL }.fakesFooled, "moving since before the fake")
        assertNull(fakeCueResult(oneCue { STILL }))
    }

    @Test
    fun mediansPerCornerAndOverall() {
        assertEquals(400, ReactionStats.median(listOf(900, 300, 400)))
        assertEquals(351, ReactionStats.median(listOf(300, 401)))
        assertNull(ReactionStats.median(emptyList()))

        val tracker = ReactionTracker()
        val starts = listOf(corner to 300L, corner to 500L, CourtDirection.FRONT_LEFT to 400L, corner to 340L)
        starts.forEachIndexed { i, (to, _) -> tracker.onCue(to, 1_000L + i * 2_000, 2_000) }
        tracker.feed(0L..9_000L) { t ->
            val i = ((t - 1_000) / 2_000).toInt()
            val since = (t - 1_000).mod(2_000L)
            if (t >= 1_000 && i < starts.size && since in starts[i].second..starts[i].second + 300) MOVE else STILL
        }
        val result = tracker.summary()!!
        assertEquals(listOf(CornerReaction(CourtDirection.FRONT_LEFT, 1, 400), CornerReaction(corner, 3, 340)), result.perCorner)
        assertEquals(370, result.medianMs)
        assertEquals(300, result.bestMs)
    }

    @Test
    fun sessionsCombineWeightedByTheirReactions() {
        val total = ReactionStats.byCorner(
            listOf(listOf(CornerReaction(corner, 5, 400)), listOf(CornerReaction(corner, 1, 900)), listOf(CornerReaction(corner, 1, 950)))
        ).getValue(corner)
        assertEquals(CornerReactionTotal(400, 7, 3), total)
        assertEquals(true, total.enough)
        assertEquals(false, total.copy(reactions = 4).enough)
        assertEquals(false, total.copy(sessions = 2).enough)
    }

    @Test
    fun missesAreKeptPerCornerAndCountAsTheSlowestReaction() {
        val rows = listOf(CornerReaction(CourtDirection.FRONT_LEFT, 5, 412))
        val missed = mapOf(CourtDirection.FRONT_LEFT to 1, corner to 6)
        val stored = ReactionStats.encode(rows, missed)
        assertEquals("FRONT_LEFT:5:412;FRONT_LEFT:missed:1;BACK_LEFT:missed:6", stored)
        assertEquals(rows, ReactionStats.decode(stored))
        assertEquals(missed, ReactionStats.decodeMissed(stored))
        assertEquals(emptyMap(), ReactionStats.decodeMissed("NOWHERE:missed:2;BACK_LEFT:missed:0;BACK_LEFT:1:380;junk"))
        assertEquals(
            mapOf(CourtDirection.FRONT_LEFT to CornerReactionTotal(412, 6, 1), corner to CornerReactionTotal(1_500, 6, 1)),
            ReactionStats.byCorner(listOf(ReactionStats.withMisses(rows, missed)))
        )
    }

    @Test
    fun storedFormRoundTripsAndToleratesBadData() {
        val rows = listOf(CornerReaction(CourtDirection.FRONT_LEFT, 5, 412), CornerReaction(corner, 1, 380))
        assertEquals("FRONT_LEFT:5:412;BACK_LEFT:1:380", ReactionStats.encode(rows))
        assertEquals(rows, ReactionStats.decode(ReactionStats.encode(rows)))
        assertEquals(emptyList(), ReactionStats.decode(null))
        assertEquals(rows.takeLast(1), ReactionStats.decode("NOWHERE:1:2;FRONT_LEFT:0:400;FRONT_RIGHT:2:-5;BACK_LEFT:1:380;junk"))
    }

    private companion object {
        const val STILL = 0.3f
        const val MOVE = 5f
    }
}
