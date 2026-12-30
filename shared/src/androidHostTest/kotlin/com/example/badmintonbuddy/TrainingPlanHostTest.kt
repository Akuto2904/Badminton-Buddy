package com.example.badmintonbuddy

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.example.badmintonbuddy.db.BadmintonDatabase
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Training plans against a real (in-memory) SQLite database. */
class TrainingPlanHostTest {
    private val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)

    @AfterTest
    fun close() = driver.close()

    private fun repository(): DrillHistoryRepository {
        BadmintonDatabase.Schema.create(driver)
        return DrillHistoryRepository(driver)
    }

    private val days = setOf(0, 2)
    private val good = KeepUp(100, 1.0)
    private suspend fun TrainingPlanRepository.active() = observeActive().first()
    private suspend fun TrainingPlanRepository.startBeginner(now: Long = 1) = start(TrainingPlans.BEGINNER, days, 18 * 60, now)

    @Test
    fun upgradingFromSchema12AddsTheTablesAndKeepsEverything() = runBlocking {
        val repository = repository()
        // Schema 12 is today's schema without the plan tables.
        driver.execute(null, "DROP TABLE PlanSessionLog", 0)
        driver.execute(null, "DROP TABLE PlanEnrollment", 0)
        repository.logCompletedDrill("Rep Limit", 1, 20, 2f, 6)

        BadmintonDatabase.Schema.migrate(driver, 12, 13)

        assertEquals(13, BadmintonDatabase.Schema.version)
        assertEquals(1, repository.observeAllDrills().first().size)
        assertNull(repository.plans.active())
        val started = repository.plans.startBeginner()
        assertEquals(started, repository.plans.active(), "the migrated tables match the queries")
        repository.plans.finishSession(started, true, listOf(5), good, 5)
        assertEquals(1, repository.plans.observeLogs(started.id).first().size)
    }

    @Test
    fun onlyOnePlanIsActive() = runBlocking {
        val plans = repository().plans
        val first = plans.startBeginner(1)
        val second = plans.start(TrainingPlans.ADVANCED, setOf(1, 3, 5), null, 2)
        assertEquals(second, plans.active())
        assertEquals(listOf(PlanStatus.ACTIVE, PlanStatus.STOPPED), plans.observeAll().first().map { it.status })
        assertEquals(first.id, plans.observeAll().first().last().id)
        plans.stop(second.id)
        assertNull(plans.active())
        assertFailsWith<IllegalArgumentException> { plans.start(TrainingPlans.BEGINNER, setOf(1), null) }
        assertFailsWith<IllegalArgumentException> { plans.start(TrainingPlans.BEGINNER, setOf(1, 7), null) }
        Unit
    }

    @Test
    fun aGoodSessionMovesOnAndMakesTheNextOneFaster() = runBlocking {
        val plans = repository().plans
        val start = plans.startBeginner()
        plans.finishSession(start, true, listOf(10, 20, 30), good, 31)
        val next = assertNotNull(plans.active())
        assertEquals(PlanState(0, 1, 30, listOf(1, 0, 0, 0)), next.state, "never faster without the player's word")
        assertEquals("Round the court", next.nextSession?.title)
        assertEquals(listOf(3f, 3f, 3f), next.nextDrills().map { it.intervalSeconds })
        val log = plans.observeLogs(start.id).first().single()
        assertEquals(PlanSessionLog(log.id, 31, 0, 0, true, 0, 30, listOf(10, 20, 30), good, null), log)
    }

    @Test
    fun aSessionEndedEarlyComesUpAgain() = runBlocking {
        val plans = repository().plans
        plans.finishSession(plans.startBeginner(), false, listOf(10), KeepUp(30, 0.6), 11)
        assertEquals(PlanState(0, 0, 32, listOf(0, 0, 0, 0)), plans.active()?.state)
    }

    @Test
    fun theAnswerCountsOnceAndOnlyWithoutAMeasurement() = runBlocking {
        val plans = repository().plans
        val start = plans.startBeginner()
        val log = plans.finishSession(start, true, listOf(10), null, 11)
        assertEquals(PlanState(0, 1, 30, listOf(0, 0, 0, 0)), plans.active()?.state)
        plans.setFeel(start.id, log.id, SessionFeel.TOO_EASY)
        plans.setFeel(start.id, log.id, SessionFeel.TOO_EASY)
        assertEquals(PlanState(0, 1, 29, listOf(1, 0, 0, 0)), plans.active()?.state)
        assertEquals(SessionFeel.TOO_EASY, plans.observeLogs(start.id).first().single().feel)
        val measured = plans.finishSession(plans.active()!!, true, listOf(20), good, 21)
        plans.setFeel(start.id, measured.id, SessionFeel.TOO_EASY)
        assertEquals(PlanState(1, 0, 28, listOf(1, 1, 0, 0)), plans.active()?.state)
        // What the speed already did isn't done again, and "too hard" takes back the step up.
        val slow = plans.finishSession(plans.active()!!, true, listOf(30), KeepUp(100, 0.6), 31)
        assertEquals(30, plans.active()?.state?.paceTenths)
        plans.setFeel(start.id, slow.id, SessionFeel.TOO_HARD)
        assertEquals(PlanState(1, 1, 30, listOf(0, 1, 0, 0)), plans.active()?.state)
        val hard = plans.finishSession(plans.active()!!, true, listOf(40), good, 41)
        assertEquals(listOf(0, 2, 0, 0), plans.active()?.state?.steps)
        plans.setFeel(start.id, hard.id, SessionFeel.TOO_HARD)
        assertEquals(PlanState(2, 0, 31, listOf(0, 1, 0, 0)), plans.active()?.state)
    }

    @Test
    fun aPlanFinishesAndItsLastWeekCanBeRepeated() = runBlocking {
        val plans = repository().plans
        val id = plans.startBeginner().id
        repeat(8) { plans.finishSession(plans.active()!!, true, listOf(it.toLong()), KeepUp(100, 0.9), it.toLong()) }
        assertNull(plans.active())
        val finished = plans.observeAll().first().single()
        assertEquals(PlanStatus.FINISHED, finished.status)
        assertNull(finished.nextSession)
        assertNull(finished.reminder(null))
        assertEquals(8, PlanSummary.of(finished.plan, finished.state, plans.observeLogs(id).first(), emptyList()).sessionsCompleted)
        val other = plans.start(TrainingPlans.ADVANCED, days, null, 50)
        plans.repeatWeek(id)
        assertEquals(id, plans.active()?.id)
        assertEquals(3 to 0, plans.active()?.state?.let { it.week to it.session })
        assertEquals(PlanStatus.STOPPED, plans.observeAll().first().first { it.id == other.id }.status)
    }

    @Test
    fun restartingBeginsAgainAndKeepsTheOldSessions() = runBlocking {
        val plans = repository().plans
        val old = plans.startBeginner()
        plans.finishSession(old, true, listOf(10), good, 11)
        val new = plans.restart(old.id, 20)
        assertNotEquals(old.id, new.id)
        assertEquals(new, plans.active())
        assertEquals(PlanState.start(TrainingPlans.BEGINNER), new.state)
        assertEquals(old.weekdays to old.reminderMinute, new.weekdays to new.reminderMinute)
        assertEquals(1, plans.observeLogs(old.id).first().size)
        assertTrue(plans.observeLogs(new.id).first().isEmpty())
    }

    @Test
    fun daysPaceAndReminderCanChange() = runBlocking {
        val plans = repository().plans
        val id = plans.start(TrainingPlans.BEGINNER, setOf(0, 1, 2, 3), 18 * 60, 1).id
        repeat(3) { plans.finishSession(plans.active()!!, true, emptyList(), null, it.toLong()) }
        assertEquals("Week 1 · Session 4 of 4: Corner to corner", plans.active()?.reminder(null)?.text)
        plans.setSchedule(id, days, 7 * 60)
        assertEquals(1 to 0, plans.active()?.state?.let { it.week to it.session }, "there is no fourth session any more")
        assertEquals(7 * 60, plans.active()?.reminder(null)?.minuteOfDay)
        plans.setSchedule(id, days, null)
        assertNull(plans.active()?.reminder(null))
        plans.setPace(id, 5)
        assertEquals(24, plans.active()?.state?.paceTenths)
    }

    @Test
    fun sessionsLinkToTheirDrillsInTheHistoryAlsoAfterARestore() = runBlocking {
        val repository = repository()
        val speed = MovementSpeedSummary(10, 2f, 3f, listOf(DirectionSpeed(CourtDirection.FRONT_LEFT, 10, 2f, 3f)), mapOf(CourtDirection.FRONT_LEFT to 4))
        suspend fun drill(at: Long) = repository.logCompletedDrill(
            "Rep Limit", 1, 20, 2f, 6, SessionExtras(60, 20, 0, CourtDirection.ALL, false, true, 10, speed), completedAtMillis = at
        )
        drill(99)
        val plans = repository.plans
        plans.finishSession(plans.startBeginner(), true, listOf(100, 200), good, 201)
        drill(100)
        drill(200)
        suspend fun linked() = plans.observeAll().first().single().let { plan ->
            val times = plans.observeLogs(plan.id).first().single().drillTimes
            repository.observeAllDrills().first().filter { it.completedAtMillis in times }.map { it.completedAtMillis }
        }
        assertEquals(listOf(200L, 100L), linked())
        assertEquals(CornerSpeed(10, 2.0), repository.usualCornerSpeeds(100)[CourtDirection.FRONT_LEFT], "earlier drills, moves only")
        assertTrue(repository.usualCornerSpeeds(99).isEmpty())

        val enrollment = plans.active()
        val logs = plans.observeLogs(enrollment!!.id).first().map { it.copy(id = 0) }
        val data = repository.backupSnapshot()
        assertEquals(1, data.counts(0).plans)
        val snapshot = AutoBackupSnapshot(AutoBackupFormat.FORMAT_VERSION, BadmintonDatabase.Schema.version, counts = data.counts(0), data = data)
        val check = AutoBackupFormat.check(AutoBackupFormat.encode(snapshot), "{}", BadmintonDatabase.Schema.version)
        val contents = BackupContents(BackupManifest(), BackupSettings(), assertIs<SnapshotCheck.Valid>(check).snapshot.data, emptyList())
        repository.deleteAllData()
        assertTrue(plans.observeAll().first().isEmpty())
        repository.applyRestore(BackupMerge.plan(BackupData(), emptySet(), contents, RestoreMode.MERGE, false), requireEmpty = true)
        assertEquals(enrollment, plans.active())
        assertEquals(logs, plans.observeLogs(enrollment.id).first().map { it.copy(id = 0) })
        assertEquals(listOf(200L, 100L), linked())
    }

    @Test
    fun mergingABackupKeepsThePlanThatIsActiveHere() {
        val active = PlanStatus.ACTIVE.name
        val here = BackupPlan("a", "beginner", status = active, week = 2)
        val merged = BackupMerge.newPlans(listOf(here), listOf(here.copy(week = 0), BackupPlan("b", "advanced", status = active)))
        assertEquals(listOf("b" to PlanStatus.STOPPED.name), merged.map { it.id to it.status })
        assertEquals(active, BackupMerge.newPlans(emptyList(), listOf(here)).single().status)
    }

    @Test
    fun aPlanThisVersionDoesNotKnowIsLeftOut() = runBlocking {
        val repository = repository()
        BadmintonDatabase(driver).trainingPlansQueries.insertBackup(BackupPlan("x", "elite", status = "ACTIVE", weekdays = "0,2"))
        assertNull(repository.plans.active())
        assertEquals(1, repository.backupSnapshot().plans.size, "but it is still backed up")
    }

    @Test
    fun theHistoryHoldsASessionAsOneWorkoutUntilItsLastDrillIsDeleted() = runBlocking {
        val repository = repository()
        val plans = repository.plans
        suspend fun drill(at: Long) = repository.logCompletedDrill("Rep Limit", 3, 24, 3f, 2, completedAtMillis = at)
        listOf(5L, 10L, 20L, 30L).forEach { drill(it) }
        val first = plans.startBeginner()
        val log = plans.finishSession(first, true, listOf(10, 20, 30), good, 31)
        // Starting another plan keeps the sessions of the one before.
        plans.start(TrainingPlans.ADVANCED, days, null, 40)

        assertEquals(2L, repository.observeTotalSessions().first(), "one drill and one plan session")
        assertEquals(1, repository.observeProgressData(0).first().planSessions.size)
        val workout = assertNotNull(repository.observePlanWorkout(log.id).first())
        assertEquals("Front and back", workout.played.title)
        assertEquals(72, workout.reps)

        repository.deleteDrills(workout.drills.map { it.id })
        assertNull(repository.observePlanWorkout(log.id).first())
        assertEquals(1L, repository.observeTotalSessions().first())
        assertEquals(1, plans.observeLogs(first.id).first().size, "the plan still knows it was done")
    }
}
