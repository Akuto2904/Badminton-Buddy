package com.example.badmintonbuddy

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PlanWorkoutsTest {
    private val utc = UtcOffsetAt.fixed(0)

    private fun drill(at: Long, reps: Int = 40, speed: Float? = null, moves: Int = 0) =
        testDrill(at, topSpeed = speed).copy(id = at, totalReps = reps, measuredMoves = moves)

    private fun session(id: Long, vararg drillTimes: Long, completed: Boolean = true) = PlayedPlanSession(
        TrainingPlans.BEGINNER,
        PlanSessionLog(id, drillTimes.last() + 5, 0, 1, completed, 0, 30, drillTimes.toList(), KeepUp(60, 0.97), SessionFeel.TOO_EASY)
    )

    @Test
    fun theDrillsOfAPlanSessionAreOneEntry() {
        val played = session(1, DONE, DONE + MINUTE, DONE + 2 * MINUTE)
        val drills = listOf(DONE + 9 * MINUTE, DONE + 2 * MINUTE, DONE + MINUTE, DONE, DONE - MINUTE).map(::drill)
        val entries = PlanWorkouts.group(drills, listOf(played, session(2, 77)))
        assertEquals(listOf(DONE + 9 * MINUTE, DONE + 2 * MINUTE + 5, DONE - MINUTE), entries.map { it.timestampMillis })
        assertEquals(3, entries.map { it.key }.distinct().size)
        val workout = (entries[1] as RecentActivity.Plan).workout
        assertEquals("Round the court" to "Beginner footwork, week 1, session 2", played.title to played.place)
        assertEquals("3 drills • 120 reps • 4m 30s", RecentActivity.planDetail(workout))
        assertEquals("All six corners", workout.titleOf(workout.drills[2]))
        assertEquals(3, PlanWorkouts.count(drills.map { it.completedAtMillis }, listOf(played.log)))
    }

    @Test
    fun deletedDrillsLeaveTheRestOfTheSession() {
        val played = session(1, DONE, DONE + MINUTE)
        val rest = PlanWorkouts.of(played, listOf(drill(DONE + MINUTE)))!!
        assertEquals(1, rest.drills.size)
        assertEquals("Four corners anticlockwise".lowercase(), rest.titleOf(rest.drills.single()).lowercase(), "named by its place in the session")
        assertNull(PlanWorkouts.of(played, emptyList()))
        assertEquals(0, PlanWorkouts.count(emptyList(), listOf(played.log)))
    }

    @Test
    fun theWeekCountsAPlanSessionOnce() {
        val played = session(1, DONE, DONE + MINUTE, DONE + 2 * MINUTE)
        val drills = listOf(DONE, DONE + MINUTE, DONE + 2 * MINUTE, DONE + 9 * MINUTE).map(::drill)
        val now = DONE + 60 * MINUTE
        val glance = ProgressStats.weekGlance(drills, emptyList(), now, utc, planSessions = listOf(played.log))
        assertEquals(2 to 160, glance.sessions to glance.reps)
        val report = ProgressStats.report(drills, emptyList(), ProgressRange.LAST_4_WEEKS, now, utc, "", planSessions = listOf(played.log))
        assertEquals(2 to 2, report.consistency.let { it.sessionsThisWeek to it.totalSessions })
    }

    @Test
    fun factsAndTheSharedCardAreAboutTheWholeSession() {
        val workout = PlanWorkouts.of(session(1, DONE, DONE + MINUTE), listOf(drill(DONE, 40, 2f, 10), drill(DONE + MINUTE, 50, 3f, 30)))!!
        assertEquals(2.75f, workout.averageSpeedMs)
        assertEquals(
            listOf(
                "Result" to "Completed", "Against your usual speed" to "You kept up well", "How it felt" to "Too easy",
                "Time between calls" to "3.0 s", "Reps" to "90", "Active time" to "3m 00s",
                "Average speed (est.)" to "2.8 m/s", "Top speed (est.)" to "3.0 m/s"
            ),
            planWorkoutFacts(workout)
        )
        assertEquals(
            "Footwork session, 15 Jan 2027\n90 reps, 2 drills\nPlayer: Dillon\nSession: Round the court\nPlan: Beginner footwork\n" +
                "Top speed: 3.0 m/s (est.)\nStreak: 2 days\nShared from Badminton Buddy",
            ShareCards.planWorkout(workout, 2, "Dillon", utc).text()
        )
        val unmeasured = PlanWorkouts.of(session(1, DONE), listOf(drill(DONE)))!!
        assertTrue(planWorkoutFacts(unmeasured).none { "speed (est.)" in it.first })
    }

    @Test
    fun healthConnectGetsOneWorkoutOnceTheSessionIsOver() {
        val drills = listOf(DONE - 9 * MINUTE, DONE, DONE + 3 * MINUTE).map(::drill)
        val playing = HealthSource.of(drills, emptyList(), emptyList(), playingSince = DONE - MINUTE)
        assertEquals(listOf(DONE - 9 * MINUTE), playing.drills.map { it.completedAtMillis })
        val done = HealthSource.of(drills, emptyList(), listOf(session(1, DONE, DONE + 3 * MINUTE)), playingSince = null)
        assertEquals(listOf(DONE - 9 * MINUTE), done.drills.map { it.completedAtMillis })
        val observed = listOf(PlaySpan(DONE - 2 * MINUTE, DONE), PlaySpan(DONE + MINUTE, DONE + 3 * MINUTE))
        val workout = HealthWorkouts.fromPlan(done.plans.single(), observed, utc)
        assertEquals("Footwork session" to false, workout.title to workout.timesEstimated)
        assertEquals(DONE - 2 * MINUTE to DONE + 3 * MINUTE, workout.startMillis to workout.endMillis)
        assertEquals("plan-${DONE + 3 * MINUTE + 5}", workout.clientRecordId)
        assertEquals(workout.clientRecordId, HealthWorkouts.sourceId(workout.clientRecordId))
        // After a reinstall the start is worked out from the first drill.
        val estimated = HealthWorkouts.fromPlan(done.plans.single(), emptyList(), utc)
        assertTrue(estimated.timesEstimated && estimated.startMillis < DONE - MINUTE)
    }

    @Test
    fun startingAPlanOffersOneGoalAndOneReminder() {
        assertEquals(PlanFit(3, true), PlanFit.of(planDays = 4, goalDays = 3, planReminder = true, dailyReminder = true))
        assertEquals(PlanFit(null, false), PlanFit.of(planDays = 3, goalDays = 3, planReminder = false, dailyReminder = true))
        assertEquals(PlanFit(null, false), PlanFit.of(planDays = 1, goalDays = 3, planReminder = true, dailyReminder = false))
    }
}
