package com.example.badmintonbuddy

import com.example.badmintonbuddy.ProgressFixtures.at
import com.example.badmintonbuddy.ProgressFixtures.uk
import kotlin.test.Test
import kotlin.test.assertEquals

class TodaysSessionTest {
    /** A Tuesday. */
    private val today = ProgressFixtures.epochDay(2026, 12, 15)

    private fun drill(day: Int, month: Int = 12, slow: CourtDirection? = CourtDirection.BACK_LEFT, pace: Float = 2f) =
        ProgressFixtures.session(
            at(2026, month, day),
            perDirection = CourtDirection.entries.map { DirectionSpeed(it, 5, if (it == slow) 1.8f else 2.4f, 3f) }
        ).copy(paceSeconds = pace)

    private fun match(day: Int, month: Int = 12) = ProgressFixtures.match(at(2026, month, day), "Me", "Lin")

    private fun session(drills: List<TrainingSessionDetail>, matches: List<SavedMatch>, day: Long = today) =
        TodaysSession.of(drills, matches, day, uk)

    private val drills = listOf(drill(8, pace = 1.5f), drill(10, pace = 2.5f), drill(9))

    @Test
    fun aNewPlayerGetsQuickStart() {
        assertEquals(TodaysSession.QuickStart, session(emptyList(), emptyList()))
        assertEquals(TodaysSession.QuickStart, session(drills.take(2), emptyList()))
    }

    @Test
    fun theWeakestCornerIsTrainedAtTheLastDrillsPace() {
        val weakest = session(drills, listOf(match(12))) as TodaysSession.WeakestCorner
        assertEquals(CourtDirection.BACK_LEFT to 2.5f, weakest.corner to weakest.paceSeconds)
        assertEquals(0.25f, weakest.gap, 0.001f)
    }

    @Test
    fun onlyTheLastFourWeeksDecideTheCorner() {
        // 23 November starts the four weeks; the older drills don't count.
        val old = listOf(drill(20, month = 11), drill(21, month = 11), drill(23, month = 11))
        assertEquals(TodaysSession.QuickStart, session(old, listOf(match(12))))
        assertEquals(TodaysSession.QuickStart, session(drills.map { it.copy(perDirection = emptyList()) }, listOf(match(12))))
    }

    @Test
    fun aMatchIsDueAfterTwoWeeksWithoutOne() {
        val level = listOf(drill(8, slow = null), drill(9, slow = null), drill(10, slow = null))
        assertEquals(TodaysSession.QuickStart, session(level, listOf(match(2))))
        assertEquals(TodaysSession.Match(everPlayed = true), session(level, listOf(match(1), match(1, month = 10))))
        assertEquals(TodaysSession.Match(everPlayed = false), session(level, emptyList()))
    }

    @Test
    fun whenBothApplyTheyTakeTurnsByDay() {
        val kinds = (0L..3L).map { session(drills, emptyList(), today + it) is TodaysSession.Match }
        assertEquals(kinds[0], !kinds[1])
        assertEquals(listOf(kinds[0], kinds[1]), kinds.drop(2))
    }

    @Test
    fun anActivePlanComesFirstAndWaitsForItsNextDay() {
        // Mondays and Thursdays; today is a Tuesday.
        val plan = PlanEnrollment(
            "p", TrainingPlans.BEGINNER, 0, PlanStatus.ACTIVE, setOf(0, 3), null, PlanState.start(TrainingPlans.BEGINNER)
        )
        fun session(day: Long, vararg done: Long) = TodaysSession.of(
            drills, emptyList(), day, uk,
            ActivePlan(plan, done.map { PlanSessionLog(it, it, 0, 0, true, 0, 30, emptyList(), null, null) })
        ) as TodaysSession.Plan
        assertEquals("Front and back", session(today).session.title)
        assertEquals(today + 2, session(today).day, "Monday was missed, so the session waits for Thursday")
        assertEquals(today + 2, session(today + 2).day)
        assertEquals(today + 6, session(today + 2, at(2026, 12, 17)).day, "done for today")
        assertEquals("tomorrow" to "on Monday", sessionDayText(today + 1, today) to sessionDayText(today + 6, today))
        val over = plan.copy(state = plan.state.copy(week = 4), status = PlanStatus.FINISHED)
        assertEquals(TodaysSession.of(drills, emptyList(), today, uk), TodaysSession.of(drills, emptyList(), today, uk, ActivePlan(over, emptyList())))
    }
}
