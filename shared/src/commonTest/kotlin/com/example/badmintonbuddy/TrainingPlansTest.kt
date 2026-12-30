package com.example.badmintonbuddy

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** What the plans contain, and how they adapt to the player. */
class TrainingPlansTest {
    private val left = CourtDirection.FRONT_LEFT
    private val right = CourtDirection.FRONT_RIGHT
    private fun sessions(plan: TrainingPlan) = plan.weeks.flatMap { it.sessions }
    private fun calls(plan: TrainingPlan, session: PlanSession, step: Int) = session.blocks.sumOf { it.doses[step].reps * plan.sets }

    // --- Content ---

    @Test
    fun plansHaveFourWeeksOfFourSessionsWithFourSteps() {
        assertEquals(listOf("beginner", "intermediate", "advanced"), TrainingPlans.ALL.map { it.id })
        for (plan in TrainingPlans.ALL) {
            assertEquals(4, plan.weeks.size)
            for (week in plan.weeks) assertEquals(4, week.sessions.size)
            for (session in sessions(plan)) for (block in session.blocks) assertEquals(PlanRules.STEPS.count(), block.doses.size, block.title)
        }
    }

    @Test
    fun noDrillIsFasterThanTheLimitOfItsLevel() {
        val limits = mapOf("beginner" to 2.4f, "intermediate" to 1.7f, "advanced" to 1.3f)
        for (plan in TrainingPlans.ALL) {
            assertTrue(plan.startPaceTenths in plan.paceTenths)
            for (session in sessions(plan)) for (block in session.blocks) for (step in PlanRules.STEPS) {
                val drill = plan.drill(block, step, plan.fastestPaceTenths)
                assertTrue(drill.intervalSeconds >= limits.getValue(plan.id), "${plan.id} ${block.title}")
                // The move after a fake still gets the whole pace.
                val fake = DrillTiming.longestFakeMillis(drill) ?: 0L
                assertTrue(drill.intervalSeconds * 1000 - fake >= plan.fastestPaceTenths * 100 - 1, "${plan.id} ${block.title}")
            }
        }
    }

    @Test
    fun aStepNeverAddsMoreThanAFifthMoreCalls() {
        for (plan in TrainingPlans.ALL) for (session in sessions(plan)) for (step in 0 until 3) {
            val before = calls(plan, session, step)
            val after = calls(plan, session, step + 1)
            assertTrue(after in before..(before * 1.2).toInt(), "${plan.id} ${session.title}: $before to $after")
        }
    }

    @Test
    fun aWeekNeverAddsMoreThanAFifthMoreCallsHoweverWellItGoes() {
        for (plan in TrainingPlans.ALL) for (days in PlanRules.DAYS) {
            var state = PlanState.start(plan)
            val weeks = mutableListOf<Int>()
            while (!state.isFinished(plan)) {
                val session = plan.sessions(state.week, days)[state.session]
                val step = plan.stepFor(session, state.steps[state.session], state.paceTenths)
                if (state.session == 0) weeks += 0
                weeks[weeks.lastIndex] += calls(plan, session, step)
                val change = PlanProgress.change(KeepUp(100, 1.5), SessionFeel.TOO_EASY, completed = true)
                state = PlanProgress.advance(PlanProgress.adapt(plan, state, state.session, step, change), days)
                assertTrue(state.paceTenths >= plan.fastestPaceTenths)
            }
            assertEquals(4, weeks.size)
            weeks.zipWithNext { a, b -> assertTrue(b <= a * 1.2, "${plan.id}, $days days: $weeks") }
        }
    }

    @Test
    fun fakesAndVariedTimingStartNoEarlierThanIntermediateWeekTwo() {
        fun has(plan: TrainingPlan, step: Int) = sessions(plan).any { s -> s.blocks.any { it.doses[step].run { fakes || varianceSeconds > 0f } } }
        assertTrue(PlanRules.STEPS.none { has(TrainingPlans.BEGINNER, it) })
        // Everyone is at step 1 in week 1, and a session comes round once a week.
        assertFalse(has(TrainingPlans.INTERMEDIATE, 0))
        assertTrue(has(TrainingPlans.INTERMEDIATE, 1))
    }

    @Test
    fun sessionsTakeFifteenToThirtyMinutesAtAnyPace() {
        for (plan in TrainingPlans.ALL) for (pace in plan.paceTenths) for (session in sessions(plan)) for (earned in PlanRules.STEPS) {
            val step = plan.stepFor(session, earned, pace)
            assertTrue(step <= earned)
            val minutes = plan.sessionSeconds(session, step, pace) / 60.0
            assertTrue(minutes in 15.0..30.0, "${plan.id} ${session.title} at $pace: $minutes")
        }
    }

    @Test
    fun patternSetsFinishWholeRounds() {
        for (plan in TrainingPlans.ALL) for (session in sessions(plan)) for (block in session.blocks) {
            val pattern = block.pattern ?: continue
            assertEquals(pattern.corners, block.corners)
            for (dose in block.doses) assertEquals(0, dose.reps % pattern.steps.size, "${plan.id} ${block.title}")
        }
    }

    // --- How well a session went ---

    private val usual = mapOf(left to CornerSpeed(50, 2.0), right to CornerSpeed(50, 1.0))

    @Test
    fun keepingUpIsMeasuredAgainstTheSameCorners() {
        // 2.0 to the left and 1.0 to the right is exactly usual, although the averages differ.
        assertEquals(1.0, KeepUp.of(listOf(mapOf(left to JudgedCalls(30, 30, 2.0), right to JudgedCalls(10, 10, 1.0))), usual)!!.ratio, 1e-9)
        // Twice as fast to one corner, half as fast to the other.
        assertEquals(1.25, KeepUp.of(listOf(mapOf(left to JudgedCalls(10, 10, 4.0)), mapOf(right to JudgedCalls(10, 10, 0.5))), usual)!!.ratio, 1e-9)
    }

    @Test
    fun withoutAUsualSpeedOnlyMissedCallsCount() {
        val few = mapOf(left to CornerSpeed(PlanRules.MIN_USUAL_MOVES - 1, 9.0))
        assertEquals(0.8, KeepUp.of(listOf(mapOf(left to JudgedCalls(20, 16, 1.0))), few)!!.ratio, 1e-9)
        assertEquals(1.0, KeepUp.of(listOf(mapOf(left to JudgedCalls(20, 20, 1.0))), emptyMap())!!.ratio, 1e-9)
    }

    @Test
    fun tooLittleOrImplausibleMovementIsNotJudged() {
        assertNull(KeepUp.of(emptyList(), usual))
        assertNull(KeepUp.of(listOf(mapOf(left to JudgedCalls(PlanRules.MIN_JUDGED_CALLS - 1, 19, 2.0))), usual))
        // The phone was probably left on a bench.
        assertNull(KeepUp.of(listOf(mapOf(left to JudgedCalls(100, 5, 0.05))), usual))
    }

    @Test
    fun theNextSessionFollowsHowThisOneWent() {
        fun of(ratio: Double, feel: SessionFeel?, completed: Boolean = true) = PlanProgress.change(KeepUp(100, ratio), feel, completed)
        // Too easy, and the speed held up: the only way to a faster pace.
        assertEquals(PlanChange(-2, 1), of(1.10, SessionFeel.TOO_EASY))
        assertEquals(PlanChange(-1, 1), of(1.09, SessionFeel.TOO_EASY))
        assertEquals(PlanChange(-1, 1), of(0.95, SessionFeel.TOO_EASY))
        assertEquals(PlanChange(0, 1), of(0.94, SessionFeel.TOO_EASY))
        assertEquals(PlanChange(1, 0), of(0.84, SessionFeel.TOO_EASY), "the speed says otherwise")
        for (feel in listOf(SessionFeel.ABOUT_RIGHT, null)) {
            assertEquals(PlanChange(0, 1), of(1.5, feel), "never faster on speed alone")
            assertEquals(PlanChange(0, 1), of(0.85, feel))
            assertEquals(PlanChange(1, 0), of(0.84, feel))
            assertEquals(PlanChange(1, 0), of(0.70, feel))
            assertEquals(PlanChange(2, -1), of(0.69, feel))
        }
        assertEquals(PlanChange(1, 0), of(1.2, SessionFeel.TOO_HARD))
        assertEquals(PlanChange(1, 0), of(0.8, SessionFeel.TOO_HARD))
        assertEquals(PlanChange(2, -1), of(0.6, SessionFeel.TOO_HARD))
        assertEquals(PlanChange(0, -1), of(1.0, null, completed = false), "ended early")
        fun felt(feel: SessionFeel?) = PlanProgress.change(null, feel, completed = true)
        assertEquals(PlanChange(-1, 1), felt(SessionFeel.TOO_EASY))
        assertEquals(PlanChange(0, 1), felt(SessionFeel.ABOUT_RIGHT))
        assertEquals(PlanChange(1, 0), felt(SessionFeel.TOO_HARD))
        assertEquals(PlanChange(0, 0), felt(null), "no answer changes nothing")
    }

    @Test
    fun paceAndStepsStayWithinTheirLimits() {
        val plan = TrainingPlans.ADVANCED
        var state = PlanState.start(plan)
        repeat(20) { state = PlanProgress.adapt(plan, state, 1, state.steps[1], PlanChange(-2, 1)) }
        assertEquals(13, state.paceTenths)
        assertEquals(listOf(0, 3, 0, 0), state.steps, "only the session that was played moves")
        repeat(20) { state = PlanProgress.adapt(plan, state, 1, state.steps[1], PlanChange(2, -1)) }
        assertEquals(22, state.paceTenths)
        assertEquals(listOf(0, 0, 0, 0), state.steps)
    }

    @Test
    fun aPlayerWhoStrugglesNeverGetsHarderSessionsAsWeeksPass() {
        val plan = TrainingPlans.INTERMEDIATE
        var state = PlanState.start(plan)
        while (!state.isFinished(plan)) {
            state = PlanProgress.advance(PlanProgress.adapt(plan, state, state.session, state.steps[state.session], PlanProgress.change(KeepUp(100, 0.8), null, true)), 3)
            assertTrue(state.paceTenths > plan.startPaceTenths)
            assertEquals(listOf(0, 0, 0, 0), state.steps)
        }
    }

    // --- Moving through the weeks ---

    @Test
    fun weeksFollowTheNumberOfDays() {
        val plan = TrainingPlans.BEGINNER
        for (days in PlanRules.DAYS) {
            var state = PlanState.start(plan)
            var count = 0
            while (!state.isFinished(plan)) { state = PlanProgress.advance(state, days); count++ }
            assertEquals(4 * days, count)
        }
        assertEquals(PlanState(1, 0, 30, listOf(0, 0, 0, 0)), PlanProgress.withDays(PlanState(0, 3, 30, listOf(0, 0, 0, 0)), 2))
        assertEquals(1, PlanProgress.withDays(PlanState(0, 1, 30, listOf(0, 0, 0, 0)), 2).session)
    }

    @Test
    fun aPlayerWhoStaysTheSameKeepsTheirPace() {
        val plan = TrainingPlans.INTERMEDIATE
        var state = PlanState.start(plan)
        // Usual speed, give or take 10%, and it feels about right or isn't answered.
        val ratios = listOf(1.0, 1.1, 0.9, 1.05, 0.95)
        var session = 0
        while (!state.isFinished(plan)) {
            val change = PlanProgress.change(KeepUp(100, ratios[session % 5]), SessionFeel.ABOUT_RIGHT.takeIf { session % 2 == 0 }, true)
            state = PlanProgress.advance(PlanProgress.adapt(plan, state, state.session, state.steps[state.session], change), 4)
            assertEquals(plan.startPaceTenths, state.paceTenths)
            session++
        }
        assertEquals(16, session)
    }

    @Test
    fun repeatingAWeekKeepsPaceAndSteps() {
        val plan = TrainingPlans.BEGINNER
        val state = PlanState(2, 2, 27, listOf(1, 2, 0, 0))
        assertEquals(state.copy(session = 0), PlanProgress.repeatWeek(state))
        assertEquals(3, PlanProgress.repeatWeek(state.copy(week = 4, session = 0)).week, "a finished plan repeats its last week")
        assertEquals(1 to 0, PlanProgress.repeatWeek(state.copy(week = 2, session = 0)).let { it.week to it.session }, "a week just begun repeats the one before")
        val fresh = PlanState.start(plan)
        assertNull(PlanProgress.weekToRepeat(fresh))
        assertEquals(fresh, PlanProgress.repeatWeek(fresh))
    }

    @Test
    fun theNextSessionIsNamed() {
        val plan = TrainingPlans.INTERMEDIATE
        assertEquals("Week 2 · Session 1 of 3: Front–back speed", planPositionText(plan, PlanState.start(plan).copy(week = 1), 3))
        assertNull(planPositionText(plan, PlanState.start(plan).copy(week = 4), 3))
    }

    // --- The end ---

    private fun log(at: Long, completed: Boolean = true, pace: Int = 18) =
        PlanSessionLog(at, at, 0, 0, completed, 0, pace, listOf(at), null, null)

    private fun drill(at: Long, speed: Float?, reaction: Int?) = TrainingSessionDetail(
        id = 900 - at, completedAtMillis = at, goalMode = "Rep Limit", totalSets = 1, totalReps = 20, paceSeconds = 2f, zonesCount = 6,
        hasDetails = true, activeSeconds = 40, goalDescription = null, directions = emptyList(), fakeCuesEnabled = false, sensorActive = true,
        movementPulses = 0, movesPerMinute = null, measuredMoves = 10, averageSpeedMs = speed, topSpeedMs = speed,
        perDirection = speed?.let { listOf(DirectionSpeed(CourtDirection.FRONT_LEFT, 10, it, it)) }.orEmpty(),
        reactions = reaction?.let { ReactionSummary(it, it, 10, 0, 0, emptyList(), 0, 0) }
    )

    @Test
    fun aFinishedPlanComparesItsEndsAndSuggestsWhatIsNext() {
        val plan = TrainingPlans.BEGINNER
        val end = PlanState(4, 0, 25, listOf(3, 3, 0, 0))
        val logs = listOf(log(1, pace = 30), log(2), log(3, completed = false), log(4), log(5), log(6))
        val drills = listOf(drill(1, 1f, 400), drill(2, 2f, 400), drill(3, 9f, 900), drill(5, 2f, 350), drill(6, 3f, 350), drill(99, 9f, 1))
        val summary = PlanSummary.of(plan, end, logs, drills)
        assertEquals(5, summary.sessionsCompleted)
        assertEquals(30 to 25, summary.paceFromTenths to summary.paceToTenths)
        assertEquals(1f, assertNotNull(summary.speedChangeMs), 0.001f)
        assertEquals(-50, summary.reactionChangeMs)
        assertEquals(plan, summary.suggested, "not at the fastest pace yet")
        assertEquals(TrainingPlans.INTERMEDIATE, PlanSummary.of(plan, end.copy(paceTenths = 24), logs, drills).suggested)
        assertEquals(TrainingPlans.ADVANCED, PlanSummary.of(TrainingPlans.ADVANCED, end.copy(paceTenths = 13), logs, drills).suggested)
        assertNull(PlanSummary.of(plan, end, logs.take(2), drills).speedChangeMs, "too few sessions to compare")
        assertNull(PlanSummary.of(plan, end, logs, emptyList()).speedChangeMs, "the history was cleared")
    }

    // --- Days and reminders ---

    /** UK time: GMT, and BST from 01:00 UTC on the last Sunday of March to the last Sunday of October (2027). */
    private val london = UtcOffsetAt { if (it in 1_806_195_600_000L until 1_824_944_400_000L) 3_600_000L else 0L }
    private val monday = LocalDays.mondayOf(LocalDays.epochDay(1_806_195_600_000L, london)) // 22 March 2027

    @Test
    fun aMissedDayWaitsForTheNextChosenOne() {
        val days = setOf(0, 2, 4)
        assertEquals(CivilDate(2027, 3, 22), LocalDays.civil(monday))
        assertEquals(monday, PlanSchedule.nextDay(monday, days, null))
        assertEquals(monday + 2, PlanSchedule.nextDay(monday, days, lastSessionDay = monday), "done for today")
        assertEquals(monday + 2, PlanSchedule.nextDay(monday + 1, days, null), "Monday was missed")
        assertEquals(monday + 7, PlanSchedule.nextDay(monday + 5, days, monday + 2), "into the next week")
        assertEquals(monday + 7, PlanSchedule.nextDay(monday, setOf(0), monday))
        assertNull(PlanSchedule.nextDay(monday, emptySet(), null))
    }

    @Test
    fun remindersKeepTheirLocalTimeAcrossTheClockChanges() {
        val reminder = PlanReminder(setOf(5, 6), 18 * 60, "")
        fun at(day: Long, hourUtc: Int) = day * LocalDays.DAY_MILLIS + hourUtc * 3_600_000L
        val saturday = PlanSchedule.nextReminderMillis(at(monday, 0), reminder, london)
        assertEquals(at(monday + 5, 18), saturday)
        assertEquals(at(monday + 6, 17), PlanSchedule.nextReminderMillis(saturday!!, reminder, london), "18:00 BST")
        val october = LocalDays.epochDay(1_824_944_400_000L, london) // Sunday 31 October 2027
        assertEquals(CivilDate(2027, 10, 31), LocalDays.civil(october))
        assertEquals(at(october - 1, 17), PlanSchedule.nextReminderMillis(at(october - 3, 0), reminder, london))
        assertEquals(at(october, 18), PlanSchedule.nextReminderMillis(at(october - 1, 17), reminder, london), "18:00 GMT")
    }

    @Test
    fun aTimeTheClocksSkipBecomesAnHourLater() {
        val sunday = monday + 6
        assertEquals(1_806_195_600_000L + 30 * 60_000, PlanSchedule.atLocalTime(sunday, 90, london)) // 01:30 becomes 02:30 BST
        assertEquals(1_806_195_600_000L + 60 * 60_000, PlanSchedule.atLocalTime(sunday, 180, london)) // 03:00 BST
        assertEquals(1_806_195_600_000L - 30 * 60_000, PlanSchedule.atLocalTime(sunday, 30, london)) // 00:30 GMT
    }

    @Test
    fun noReminderOnADayThatIsDone() {
        val reminder = PlanReminder(setOf(0, 3), 18 * 60, "", lastSessionDay = monday)
        val morning = monday * LocalDays.DAY_MILLIS + 9 * 3_600_000L
        assertEquals((monday + 3) * LocalDays.DAY_MILLIS + 18 * 3_600_000L, PlanSchedule.nextReminderMillis(morning, reminder, london))
        val evening = monday * LocalDays.DAY_MILLIS + 20 * 3_600_000L
        assertEquals(
            (monday + 3) * LocalDays.DAY_MILLIS + 18 * 3_600_000L,
            PlanSchedule.nextReminderMillis(evening, reminder.copy(lastSessionDay = null), london), "today's time has passed"
        )
        assertEquals(setOf(0, 2, 4), PlanSchedule.decodeWeekdays(PlanSchedule.encodeWeekdays(setOf(4, 0, 2))))
        assertEquals(setOf(1), PlanSchedule.decodeWeekdays("1,9,x"))
    }
}
