package com.example.badmintonbuddy

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PlanTextTest {
    private val plan = TrainingPlans.INTERMEDIATE

    private fun log(ratio: Double?, feel: SessionFeel?, pace: Int = 22, step: Int = 1, week: Int = 0, completed: Boolean = true) =
        PlanSessionLog(1, 1, week, 0, completed, step, pace, emptyList(), ratio?.let { KeepUp(100, it) }, feel)

    @Test
    fun theSummarySaysWhatTheSessionChanges() {
        fun pace(log: PlanSessionLog) = paceChangeText(plan, log)
        assertNull(pace(log(1.0, null)), "it depends on the answer")
        assertNull(pace(log(null, null)))
        assertEquals("The next session is 0.1 s slower.", pace(log(0.8, null)))
        assertEquals("The next session is 0.2 s faster.", pace(log(1.2, SessionFeel.TOO_EASY)))
        assertEquals("The next session is 0.1 s faster.", pace(log(1.2, SessionFeel.TOO_EASY, pace = 18)), "only as far as the plan goes")
        assertEquals("You're at this plan's fastest pace.", pace(log(1.2, SessionFeel.TOO_EASY, pace = 17)))
        assertEquals("This is already the plan's gentlest pace.", pace(log(0.5, SessionFeel.TOO_HARD, pace = 26)))
        assertEquals("Your speed dropped a little, so the pace stays the same.", pace(log(0.9, SessionFeel.TOO_EASY)))
        assertEquals("The pace stays the same.", pace(log(1.2, SessionFeel.ABOUT_RIGHT)))

        fun step(log: PlanSessionLog) = stepChangeText(plan, log)
        assertNull(step(log(1.0, null)))
        assertEquals("Next week this session asks a little more.", step(log(1.0, SessionFeel.ABOUT_RIGHT)))
        assertNull(step(log(1.0, SessionFeel.ABOUT_RIGHT, week = 3)), "there is no next week")
        assertNull(step(log(1.0, SessionFeel.ABOUT_RIGHT, step = 3)))
        assertEquals("Next week this session is a little easier.", step(log(0.6, SessionFeel.TOO_HARD)))
        assertEquals("This session comes up again, a little easier.", step(log(1.0, null, completed = false)))
        assertEquals("This session comes up again.", step(log(1.0, null, completed = false, step = 0)))
    }

    @Test
    fun daysAndPlaceInThePlan() {
        val enrollment = PlanEnrollment("p", plan, 0, PlanStatus.ACTIVE, setOf(4, 0, 2), 18 * 60 + 5, PlanState(1, 0, 22, listOf(0, 0, 0, 0)))
        assertEquals("Mon, Wed, Fri. Reminder at 18:05", scheduleText(enrollment))
        assertEquals("Mon, Wed, Fri. No reminder", scheduleText(enrollment.copy(reminderMinute = null)))
        assertEquals("Intermediate footwork, 3 of 12 sessions done", planProgressText(enrollment))
        assertEquals("Repeat last week", repeatWeekLabel(enrollment))
        assertEquals("Repeat this week", repeatWeekLabel(enrollment.copy(state = enrollment.state.copy(session = 1))))
        assertNull(repeatWeekLabel(enrollment.copy(state = PlanState.start(plan))))
        assertEquals(12 to 12, planPosition(enrollment.copy(state = enrollment.state.copy(week = 4))))
        assertEquals("3 sets of 22, 2.5 s apart, random timing, fake calls", planDrillText(plan.drill(plan.weeks[0].sessions[0].blocks[3], 2, 22)))
    }

    @Test
    fun aFinishedPlanShowsOnlyWhatWasMeasured() {
        val measured = PlanSummary(12, 22, 18, speedChangeMs = 0.24f, reactionChangeMs = -35, suggested = plan)
        assertEquals(
            listOf("12" to "Sessions", "2.2 to 1.8 s" to "Between calls", "+0.2 m/s" to "Average speed", "−35 ms" to "Reaction time"),
            planSummaryFigures(measured)
        )
        assertEquals("2.2 s", planSummaryFigures(measured.copy(paceToTenths = 22))[1].first)
        assertEquals(2, planSummaryFigures(measured.copy(speedChangeMs = null, reactionChangeMs = null)).size)
        assertEquals("You reached this plan's fastest pace, so Advanced footwork is next.", suggestionText(plan, TrainingPlans.ADVANCED))
        assertEquals("Do it once more to bring your pace down, or move up to Advanced footwork if it already feels comfortable.", suggestionText(plan, plan))
    }
}
