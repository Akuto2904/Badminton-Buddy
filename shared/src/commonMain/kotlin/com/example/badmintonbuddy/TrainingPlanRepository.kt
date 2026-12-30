package com.example.badmintonbuddy

import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToList
import com.example.badmintonbuddy.db.BadmintonDatabase
import com.example.badmintonbuddy.db.PlanEnrollment as EnrollmentRow
import com.example.badmintonbuddy.db.PlanSessionLog as LogRow
import kotlin.random.Random
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

enum class PlanStatus { ACTIVE, FINISHED, STOPPED }

/** A plan the player has started. */
data class PlanEnrollment(
    val id: String,
    val plan: TrainingPlan,
    val startedAtMillis: Long,
    val status: PlanStatus,
    /** 0 = Monday. */
    val weekdays: Set<Int>,
    /** Minutes after midnight, or null without a reminder. */
    val reminderMinute: Int?,
    val state: PlanState
) {
    val days: Int get() = weekdays.size

    /** The session that waits for the player, or null once the plan is finished. */
    val nextSession: PlanSession? get() = if (state.isFinished(plan)) null else plan.sessions(state.week, days).getOrNull(state.session)

    /** The step [nextSession] is played at. */
    val nextStep: Int get() = nextSession?.let { plan.stepFor(it, state.steps[state.session], state.paceTenths) } ?: 0

    /** The drills of [nextSession], in order. */
    fun nextDrills(): List<DrillConfig> = nextSession?.blocks.orEmpty().map { plan.drill(it, nextStep, state.paceTenths) }

    /** What the phone's scheduler needs, or null when there is nothing to remind of. */
    fun reminder(lastSessionDay: Long?): PlanReminder? {
        val minute = reminderMinute?.takeIf { status == PlanStatus.ACTIVE } ?: return null
        return PlanReminder(weekdays, minute, planPositionText(plan, state, days) ?: return null, lastSessionDay)
    }
}

/** One plan session the player did, or ended early. */
data class PlanSessionLog(
    val id: Long,
    val finishedAtMillis: Long,
    val week: Int,
    val session: Int,
    val completed: Boolean,
    val step: Int,
    val paceTenths: Int,
    /** When each of its drills finished, which is also the time of the drill's row in the history. */
    val drillTimes: List<Long>,
    /** Null when it couldn't be measured. */
    val keepUp: KeepUp?,
    val feel: SessionFeel?
)

/** The player's training plans. At most one is active. */
class TrainingPlanRepository internal constructor(private val database: BadmintonDatabase) {
    private val queries = database.trainingPlansQueries

    /** Newest first. Plans this app version doesn't know are left out. */
    fun observeAll(): Flow<List<PlanEnrollment>> =
        queries.selectAllEnrollments().asFlow().mapToList(Dispatchers.Default).map { it.mapNotNull(::fromRow) }

    fun observeActive(): Flow<PlanEnrollment?> = observeAll().map { all -> all.firstOrNull { it.status == PlanStatus.ACTIVE } }

    fun observe(id: String): Flow<PlanEnrollment?> = observeAll().map { all -> all.firstOrNull { it.id == id } }

    /** Oldest first. */
    fun observeLogs(enrollmentId: String): Flow<List<PlanSessionLog>> =
        queries.selectLogs(enrollmentId).asFlow().mapToList(Dispatchers.Default).map { it.map(::fromRow) }

    /** Every session that was played, of all plans this app version knows, oldest first. */
    fun observePlayed(): Flow<List<PlayedPlanSession>> = combine(
        queries.selectAllEnrollments().asFlow().mapToList(Dispatchers.Default),
        queries.selectAllLogs().asFlow().mapToList(Dispatchers.Default)
    ) { enrollments, logs ->
        val plans = enrollments.mapNotNull { row -> TrainingPlans.byId(row.planId)?.let { row.id to it } }.toMap()
        logs.mapNotNull { row -> plans[row.enrollmentId]?.let { PlayedPlanSession(it, fromRow(row)) } }
    }

    /** Starts [plan] from the beginning. A plan that was active is stopped; its sessions stay on record. */
    suspend fun start(plan: TrainingPlan, weekdays: Set<Int>, reminderMinute: Int?, nowMillis: Long = currentTimeMillis()): PlanEnrollment =
        withContext(Dispatchers.Default) {
            checkSchedule(weekdays, reminderMinute)
            val new = PlanEnrollment(
                "plan-" + Random.nextLong().toULong().toString(16).padStart(16, '0'),
                plan, nowMillis, PlanStatus.ACTIVE, weekdays, reminderMinute, PlanState.start(plan)
            )
            database.transaction {
                queries.stopActiveEnrollments()
                queries.insertEnrollment(
                    new.id, plan.id, plan.version.toLong(), nowMillis, new.status.name, PlanSchedule.encodeWeekdays(weekdays),
                    reminderMinute?.toLong(), 0, 0, new.state.paceTenths.toLong(), encodeSteps(new.state.steps)
                )
            }
            new
        }

    /** The same plan and days once more, from its first session, starting pace and easiest steps. */
    suspend fun restart(id: String, nowMillis: Long = currentTimeMillis()): PlanEnrollment {
        val old = withContext(Dispatchers.Default) { find(id) }
        return start(old.plan, old.weekdays, old.reminderMinute, nowMillis)
    }

    /** Back to the first session of the week, see [PlanProgress.weekToRepeat], at the pace and steps the player has now. */
    suspend fun repeatWeek(id: String) = change(id) {
        // A finished plan becomes the active one again.
        if (it.status != PlanStatus.ACTIVE) queries.stopActiveEnrollments()
        it.copy(state = PlanProgress.repeatWeek(it.state), status = PlanStatus.ACTIVE)
    }

    /** The player's own choice of pace for the next session, kept within the plan's limits. */
    suspend fun setPace(id: String, paceTenths: Int) =
        change(id) { it.copy(state = it.state.copy(paceTenths = paceTenths.coerceIn(it.plan.paceTenths))) }

    suspend fun stop(id: String) = change(id) { it.copy(status = PlanStatus.STOPPED) }

    suspend fun setSchedule(id: String, weekdays: Set<Int>, reminderMinute: Int?) {
        checkSchedule(weekdays, reminderMinute)
        change(id) {
            queries.updateEnrollmentSchedule(PlanSchedule.encodeWeekdays(weekdays), reminderMinute?.toLong(), id)
            it.copy(weekdays = weekdays, state = PlanProgress.withDays(it.state, weekdays.size)).finishedIfOver()
        }
    }

    /**
     * Records the session [played] (as it was when the session started) and sets up the next one. A session
     * that was ended early comes up again. Returns the record, so [setFeel] can add the player's answer.
     */
    suspend fun finishSession(
        played: PlanEnrollment, completed: Boolean, drillTimes: List<Long>, keepUp: KeepUp?, finishedAtMillis: Long = currentTimeMillis()
    ): PlanSessionLog = withContext(Dispatchers.Default) {
        database.transactionWithResult {
            queries.insertSessionLog(
                played.id, finishedAtMillis, played.state.week.toLong(), played.state.session.toLong(), completed.toDbLong(),
                played.nextStep.toLong(), played.state.paceTenths.toLong(), drillTimes.joinToString(","),
                keepUp?.ratio, (keepUp?.calls ?: 0).toLong(), null
            )
            val log = fromRow(queries.selectLogById(queries.lastInsertedLog().executeAsOne()).executeAsOne())
            changeNow(played.id) {
                // The days may have changed meanwhile, but this session is still the one that was played.
                var state = PlanProgress.adapt(it.plan, it.state, log.session, log.step, PlanProgress.change(keepUp, null, completed))
                val stillNext = it.state.week == log.week && it.state.session == log.session
                if (completed && stillNext) state = PlanProgress.advance(state, it.days)
                it.copy(state = state).finishedIfOver()
            }
            log
        }
    }

    /**
     * The answer to "How did it feel?". Only the first one counts. [finishSession] has already done what the
     * speed says, so this adds only the difference the answer makes to the pace.
     */
    suspend fun setFeel(enrollmentId: String, logId: Long, feel: SessionFeel) = withContext(Dispatchers.Default) {
        database.transaction {
            val log = fromRow(queries.selectLogById(logId).executeAsOne())
            if (log.feel != null) return@transaction
            queries.updateLogFeel(feel.name, logId)
            changeNow(enrollmentId) {
                val done = PlanProgress.change(log.keepUp, null, log.completed)
                val change = PlanProgress.change(log.keepUp, feel, log.completed)
                it.copy(
                    state = PlanProgress.adapt(
                        it.plan, it.state, log.session, log.step, change.copy(paceTenths = change.paceTenths - done.paceTenths)
                    )
                )
            }
        }
    }

    private suspend fun change(id: String, change: (PlanEnrollment) -> PlanEnrollment) = withContext(Dispatchers.Default) {
        database.transaction { changeNow(id, change) }
    }

    private fun changeNow(id: String, change: (PlanEnrollment) -> PlanEnrollment) {
        val new = change(find(id))
        val state = new.state
        queries.updateEnrollmentState(new.status.name, state.week.toLong(), state.session.toLong(), state.paceTenths.toLong(), encodeSteps(state.steps), id)
    }

    private fun PlanEnrollment.finishedIfOver() = when {
        status == PlanStatus.STOPPED -> this
        state.isFinished(plan) -> copy(status = PlanStatus.FINISHED)
        else -> this
    }

    private fun find(id: String): PlanEnrollment =
        queries.selectEnrollmentById(id).executeAsOneOrNull()?.let(::fromRow) ?: error("This training plan no longer exists.")

    private fun checkSchedule(weekdays: Set<Int>, reminderMinute: Int?) {
        require(weekdays.size in PlanRules.DAYS && weekdays.all { it in 0..6 }) { "Pick 2 to 4 days." }
        require(reminderMinute == null || reminderMinute in 0 until 24 * 60) { "Pick a time of day." }
    }

    private fun fromRow(row: EnrollmentRow): PlanEnrollment? {
        val plan = TrainingPlans.byId(row.planId) ?: return null
        val status = PlanStatus.entries.firstOrNull { it.name == row.status } ?: return null
        val weekdays = PlanSchedule.decodeWeekdays(row.weekdays).takeIf { it.size in PlanRules.DAYS } ?: return null
        val start = PlanState.start(plan)
        val saved = row.steps.split(',').map { it.toIntOrNull()?.coerceIn(PlanRules.STEPS) ?: 0 }
        return PlanEnrollment(
            id = row.id, plan = plan, startedAtMillis = row.startedAtMillis, status = status, weekdays = weekdays,
            reminderMinute = row.reminderMinute?.toInt()?.takeIf { it in 0 until 24 * 60 },
            // A plan can change in an app update, so nothing stored is trusted to fit it.
            state = PlanState(
                week = row.week.toInt().coerceIn(0, plan.weeks.size),
                session = row.session.toInt().coerceIn(0, weekdays.size - 1),
                paceTenths = row.paceTenths.toInt().coerceIn(plan.paceTenths),
                steps = start.steps.indices.map { saved.getOrElse(it) { 0 } }
            )
        )
    }

    private fun fromRow(row: LogRow) = PlanSessionLog(
        id = row.id, finishedAtMillis = row.finishedAtMillis, week = row.week.toInt(), session = row.session.toInt(),
        completed = row.completed != 0L, step = row.step.toInt().coerceIn(PlanRules.STEPS), paceTenths = row.paceTenths.toInt(),
        drillTimes = row.drillTimes.split(',').mapNotNull { it.toLongOrNull() },
        keepUp = row.keepUp?.let { KeepUp(row.judgedCalls.toInt(), it) },
        feel = SessionFeel.entries.firstOrNull { it.name == row.feel }
    )

    private fun encodeSteps(steps: List<Int>) = steps.joinToString(",")
}
