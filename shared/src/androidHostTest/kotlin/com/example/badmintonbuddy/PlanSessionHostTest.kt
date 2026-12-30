package com.example.badmintonbuddy

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.example.badmintonbuddy.db.BadmintonDatabase
import kotlin.random.Random
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

/** A training plan session from its warm-up to its summary, on the real drill engine and a real (in-memory) database. */
@OptIn(ExperimentalCoroutinesApi::class)
class PlanSessionHostTest {
    private val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)

    @AfterTest
    fun close() = driver.close()

    private object Silent : DrillSounds, DrillBackground {
        override val spokenSupported = false
        override val clipsVersion = MutableStateFlow(0)
        override suspend fun prepare(packs: Set<CuePack>) = false
        override suspend fun refresh(packs: Set<CuePack>) = false
        override fun prepareTick() = Unit
        override fun clipMillis(phrase: CuePhrase): Long? = null
        override fun play(phrase: CuePhrase, left: Float, right: Float, lowerMusic: Boolean) = false
        override fun beep() = Unit
        override fun tick() = Unit
        override fun stop() = Unit
        override fun playsOverBluetooth() = false
        override val unavailableMessage: String? = null
        override fun running() = Unit
        override fun paused() = Unit
        override fun ended() = Unit
    }

    private inner class Player(val scope: TestScope) {
        val repository = BadmintonDatabase.Schema.create(driver).let { DrillHistoryRepository(driver) }
        val saved = mutableListOf<Long>()
        val controller = DrillSessionController(
            scope = scope.backgroundScope,
            cues = DrillCues(Silent, { DrillCueSettings() }, { false }),
            sensor = object : DrillMotionSensor {
                override val isAvailable = false
                override fun clockMillis() = scope.currentTime
                override fun start(onPulse: () -> Unit, onSpeed: (Float) -> Unit, onMotion: (Float, Long) -> Unit) = Unit
                override fun stop() = Unit
            },
            background = Silent,
            settings = { DrillCueSettings() },
            saveDrill = { saved += it.finishedAtMillis },
            now = { scope.currentTime },
            random = Random(1)
        )
        val runner = PlanSessionRunner(controller, scope.backgroundScope, { repository }, { scope.currentTime })
        val stage get() = runner.run?.stage

        suspend fun begin(): PlanEnrollment {
            val plan = repository.plans.start(TrainingPlans.BEGINNER, setOf(0, 2), null, 1)
            runner.open(plan)
            return plan
        }

        /** The database works on real threads, outside the test's own clock. */
        fun waitForRecord(): PlanResult {
            repeat(1_000) {
                scope.runCurrent()
                runner.run?.result?.takeIf { it.log != null || it.saveFailed }?.let { return it }
                Thread.sleep(5)
            }
            error("The session was never recorded")
        }

        fun advance(millis: Long) {
            scope.advanceTimeBy(millis)
            scope.runCurrent()
        }
    }

    @Test
    fun aWholeSessionMovesThePlanOn() = runTest {
        val p = Player(this)
        val plan = p.begin()
        assertEquals(PlanStage.WARM_UP, p.stage)
        assertFalse(p.controller.uiState.session.isDrillActive, "the warm-up comes first")
        p.runner.startDrills()
        assertEquals(PlanStage.DRILLS, p.stage)
        p.advance(40 * 60_000)
        assertEquals(PlanStage.COOL_DOWN, p.stage)
        assertNull(p.controller.uiState.session.finished, "the plan's own summary replaces the drill's")
        val result = p.waitForRecord()
        assertTrue(result.completed)
        assertEquals(3, result.drills.size)
        val log = assertNotNull(result.log)
        assertEquals(p.saved, log.drillTimes, "each drill can be found in the history")
        assertNull(log.keepUp, "nothing was measured")
        assertEquals(PlanState(0, 1, 30, listOf(0, 0, 0, 0)), p.repository.plans.observe(plan.id).first()?.state)
        p.runner.onBack()
        assertEquals(PlanStage.SUMMARY, p.stage)
        p.runner.close()
        assertNull(p.runner.run)
    }

    @Test
    fun endingAsksFirstAndTheSessionComesUpAgain() = runTest {
        val p = Player(this)
        val plan = p.begin()
        p.runner.startDrills()
        p.advance(60_000)
        p.runner.askToEnd()
        assertTrue(p.runner.run!!.askingToEnd && p.controller.uiState.session.isPaused)
        p.runner.answerEnd(false)
        assertFalse(p.runner.run!!.askingToEnd)
        assertTrue(p.controller.uiState.session.let { it.isDrillActive && it.isPaused })
        p.controller.togglePause()
        p.advance(5_000)
        p.runner.onBack()
        assertTrue(p.controller.uiState.session.isPaused, "Back pauses first")
        p.runner.onBack()
        assertTrue(p.runner.run!!.askingToEnd, "and then asks")
        p.runner.answerEnd(true)
        assertEquals(PlanStage.COOL_DOWN, p.stage)
        assertFalse(p.waitForRecord().completed)
        val state = p.repository.plans.observe(plan.id).first()?.state
        assertEquals(0 to 0, state?.let { it.week to it.session })
    }

    @Test
    fun leavingBeforeTheFirstCallRecordsNothing() = runTest {
        val p = Player(this)
        val plan = p.begin()
        p.runner.onBack()
        assertNull(p.runner.run, "Back leaves the warm-up")
        p.runner.open(plan)
        p.runner.startDrills()
        p.runner.askToEnd()
        p.runner.answerEnd(true)
        assertNull(p.runner.run)
        p.runner.open(plan)
        p.runner.startDrills()
        p.advance(60_000)
        p.runner.reset()
        p.controller.reset()
        p.advance(1_000)
        assertNull(p.runner.run)
        assertEquals(emptyList(), p.repository.plans.observeLogs(plan.id).first(), "erased data doesn't come back")
    }

    @Test
    fun theReminderFollowsTheActivePlan() = runTest {
        val p = Player(this)
        val plans = p.repository.plans
        assertNull(plans.observeActivePlan().first())
        val plan = plans.start(TrainingPlans.BEGINNER, setOf(0, 2), 18 * 60, 1)
        val day = LocalDays.DAY_MILLIS * 20_000
        plans.finishSession(plan, true, listOf(day), null, day + 1)
        val active = assertNotNull(plans.observeActivePlan().first())
        val tz = UtcOffsetAt.fixed(0)
        val reminder = assertNotNull(active.enrollment.reminder(active.lastSessionDay(tz)))
        assertEquals(20_000L, reminder.lastSessionDay)
        assertEquals("Week 1 · Session 2 of 2: Round the court", reminder.text)
    }
}
