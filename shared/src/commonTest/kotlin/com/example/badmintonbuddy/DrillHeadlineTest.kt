package com.example.badmintonbuddy

import com.example.badmintonbuddy.ProgressFixtures.at
import com.example.badmintonbuddy.ProgressFixtures.session
import com.example.badmintonbuddy.ProgressFixtures.uk
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DrillHeadlineTest {
    /** Finished on Tuesday 15 December 2026 at noon unless told otherwise. */
    private fun drill(
        average: Float? = 2.4f,
        moves: Int = 20,
        reps: Int = 20,
        finishedAt: Long = at(2026, 12, 15)
    ) = FinishedDrill(
        config = QUICK_START_DRILL,
        setsPlayed = 1,
        totalReps = reps,
        finishedAtMillis = finishedAt,
        endedEarly = false,
        extras = SessionExtras(
            activeSeconds = 42,
            targetReps = 20,
            targetDurationSeconds = 0,
            directions = CourtDirection.ALL,
            fakeCuesEnabled = false,
            sensorActive = average != null,
            movementPulses = moves,
            speed = average?.let { MovementSpeedSummary(averageMs = it, topMs = it + 1f, moves = moves, perDirection = emptyList()) }
        )
    )

    private fun earlier(day: Int, average: Float? = 2.0f, month: Int = 12, reps: Int = 20, moves: Int = 20) =
        session(at(2026, month, day), sensor = average != null, average = average, reps = reps).copy(measuredMoves = moves)

    /** Without [days], the player was also active on the day itself, so a streak is never the news. */
    private fun headline(drill: FinishedDrill, history: List<TrainingSessionDetail>, days: List<Long> = listOf(at(2026, 12, 15, 8))) =
        DrillHeadline.of(drill, history, history.map { it.completedAtMillis } + days, uk)

    @Test
    fun theFirstDrillIsWorthCelebrating() {
        assertEquals(DrillHeadline("First drill done", "20 reps in 0m 42s", isBest = true), headline(drill(), emptyList()))
    }

    @Test
    fun itsOwnHistoryRowIsNotAnEarlierDrill() {
        val saved = session(at(2026, 12, 15), average = 2.4f)
        assertEquals("First drill done", headline(drill(), listOf(saved)).title)
    }

    @Test
    fun theFastestAverageOfAllLeads() {
        val history = listOf(earlier(1, 2.0f, month = 10), earlier(2, 2.2f, month = 11), earlier(10, 2.1f))
        assertEquals(
            DrillHeadline("Fastest average yet", "2.4 m/s, up from 2.2 with the same corners", isBest = true),
            headline(drill(), history)
        )
    }

    @Test
    fun twoEarlierDrillsAreTooFewForARecord() {
        val history = listOf(earlier(1, 2.0f, month = 10), earlier(2, 2.2f, month = 11))
        assertFalse(headline(drill(), history).isBest)
    }

    @Test
    fun theFastestThisMonthIsNewsWhenOlderDrillsWereFaster() {
        val history = listOf(earlier(1, 3.0f, month = 11), earlier(3, 2.2f), earlier(10, 2.3f))
        assertEquals(
            DrillHeadline("Fastest average this month", "2.4 m/s, up from 2.3 with the same corners", isBest = true),
            headline(drill(), history)
        )
        // One earlier drill this month isn't much to beat.
        assertFalse(headline(drill(), history.dropLast(1)).isBest)
    }

    @Test
    fun aSpeedThatLooksTheSameIsNotARecord() {
        val history = listOf(earlier(1, 2.36f), earlier(3, 2.2f), earlier(10, 2.0f))
        assertEquals(
            DrillHeadline("20 reps done", "2.4 m/s on average. That matches your best this month."),
            headline(drill(average = 2.44f), history)
        )
    }

    @Test
    fun onlyDrillsToTheSameCornersAreCompared() {
        // Three slow drills to the net only: being quicker over the whole court isn't a record.
        val net = listOf(earlier(1), earlier(3), earlier(10)).map { it.copy(directions = CourtDirection.FRONT_ONLY.toList()) }
        assertEquals(DrillHeadline("20 reps done", "Active for 0m 42s"), headline(drill(), net))
        val whole = listOf(earlier(2, 2.1f), earlier(4, 2.2f), earlier(5, 2.3f))
        assertEquals("2.4 m/s, up from 2.3 with the same corners", headline(drill(), net + whole).detail)
    }

    @Test
    fun aHandfulOfMovesNeitherSetsNorHoldsARecord() {
        val slow = listOf(earlier(1), earlier(3), earlier(10))
        assertFalse(headline(drill(average = 5f, moves = DrillHeadline.MIN_MOVES - 1), slow).isBest)
        val fluke = earlier(11, 5f, moves = DrillHeadline.MIN_MOVES - 1)
        assertEquals("2.4 m/s, up from 2.0 with the same corners", headline(drill(), slow + fluke).detail)
    }

    @Test
    fun mostRepsCountsWithoutASensor() {
        val history = listOf(earlier(1, null), earlier(3, null, reps = 40), earlier(10, null))
        assertEquals(
            DrillHeadline("Most reps in one drill", "60 reps, up from 40", isBest = true),
            headline(drill(average = null, reps = 60), history)
        )
        assertFalse(headline(drill(average = null, reps = 40), history).isBest)
    }

    @Test
    fun meetingTheWeeklyGoalComesBeforeTheStreak() {
        // Tuesday's drill: with Monday that makes two days this week, and three in a row.
        val history = listOf(earlier(1, 3.0f), earlier(13), earlier(14))
        fun headline(goalDays: Int) = DrillHeadline.of(drill(), history, history.map { it.completedAtMillis }, uk, goalDays)
        assertEquals(DrillHeadline("Weekly goal met", "2 days trained this week", isBest = true), headline(2))
        assertEquals("3 days in a row", headline(3).title)
        assertEquals("3 days in a row", headline(1).title) // met on Monday, so it isn't news today
    }

    @Test
    fun aStreakIsNewsOnceADay() {
        val history = listOf(earlier(13, 3f), earlier(14, 3f))
        assertEquals(DrillHeadline("3 days in a row", "20 reps in 0m 42s today"), headline(drill(), history, days = emptyList()))
        // A match this morning already made it three days.
        assertEquals("20 reps done", headline(drill(), history).title)
        // Yesterday was missed.
        assertEquals("20 reps done", headline(drill(), history.take(1), days = emptyList()).title)
    }

    @Test
    fun anOrdinaryDrillSaysWhatThereIsToBeat() {
        val history = listOf(earlier(1, 2.9f), earlier(3, 2.2f))
        assertEquals(
            DrillHeadline("20 reps done", "2.4 m/s on average. Your best this month with the same corners is 2.9."),
            headline(drill(), history)
        )
        assertEquals("Active for 0m 42s", headline(drill(average = null), history).detail)
        assertEquals("Active for 0m 42s", headline(drill(), listOf(earlier(1, 2.9f, month = 9))).detail)
        assertEquals("1 rep done", headline(drill(average = null, reps = 1), history).title)
    }

    @Test
    fun monthsAreLocal() {
        // 23:30 UTC on 31 May is already June in the UK, so May's drills no longer count.
        val history = listOf(earlier(1, 2.0f, month = 5), earlier(2, 2.1f, month = 5), earlier(3, 3f, month = 1))
        val juneInTheUk = drill(finishedAt = at(2026, 5, 31, 23, 30))
        assertFalse(DrillHeadline.of(juneInTheUk, history, emptyList(), uk).isBest)
        assertTrue(DrillHeadline.of(juneInTheUk, history, emptyList(), UtcOffsetAt.fixed(0)).isBest)
    }
}
