package com.example.badmintonbuddy

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** The parts of a training plan session, in order. */
enum class PlanStage { WARM_UP, DRILLS, COOL_DOWN, SUMMARY }

/** How the drills of a session went. */
data class PlanResult(
    val drills: List<FinishedDrill>,
    val completed: Boolean,
    /** Null until it is saved, and if that failed. */
    val log: PlanSessionLog? = null,
    val saveFailed: Boolean = false
)

/** The session the player is in, from the warm-up to its summary. */
data class PlanRun(
    /** The plan as it was at the start, so [PlanEnrollment.nextSession] is the session being played. */
    val played: PlanEnrollment,
    /** Tells one session from the next. */
    val startedAtMillis: Long,
    val stage: PlanStage = PlanStage.WARM_UP,
    /** Asking whether to end the drills early. They are paused meanwhile. */
    val askingToEnd: Boolean = false,
    /** From the end of the drills. */
    val result: PlanResult? = null
)

/**
 * Takes the player through a session of their training plan. It belongs to the app rather than a screen, like
 * the drill engine it drives, so a session goes on in a pocket. The session is recorded as soon as its drills
 * end: closing the app during the cool-down loses nothing. Main thread only.
 */
class PlanSessionRunner internal constructor(
    private val controller: DrillSessionController,
    private val scope: CoroutineScope,
    private val repository: () -> DrillHistoryRepository?,
    private val now: () -> Long = ::currentTimeMillis
) {
    /** Null when no plan session is going on. */
    var run: PlanRun? by mutableStateOf(null)
        private set

    /** Opens the next session of [plan] at its warm-up. */
    fun open(plan: PlanEnrollment) {
        if (run != null || controller.uiState.session.isDrillActive || plan.nextSession == null) return
        controller.closeSummary()
        run = PlanRun(plan, now())
    }

    fun startDrills() {
        val current = run?.takeIf { it.stage == PlanStage.WARM_UP } ?: return
        val startedAt = now()
        val started = controller.startBlocks(current.played.nextDrills(), current.played.plan.blockRestSeconds) { drills, completed ->
            onDrillsEnded(startedAt, drills, completed)
        }
        if (started) run = current.copy(stage = PlanStage.DRILLS)
    }

    private fun onDrillsEnded(startedAt: Long, drills: List<FinishedDrill>, completed: Boolean) {
        val current = run ?: return
        // The plan has a summary of its own.
        controller.closeSummary()
        // Not one call was played: nothing happened, and the session keeps waiting.
        if (drills.isEmpty()) {
            run = null
            return
        }
        run = current.copy(stage = PlanStage.COOL_DOWN, askingToEnd = false, result = PlanResult(drills, completed))
        scope.launch {
            val log = try {
                record(current.played, startedAt, drills, completed)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                logWarning("PlanSession", "Unable to save the plan session: ${error.message}")
                null
            }
            // The player may have left the summary already.
            run?.takeIf { it.startedAtMillis == current.startedAtMillis }?.let {
                run = it.copy(result = it.result?.copy(log = log, saveFailed = log == null))
            }
        }
    }

    private suspend fun record(played: PlanEnrollment, startedAt: Long, drills: List<FinishedDrill>, completed: Boolean): PlanSessionLog? {
        val store = repository() ?: return null
        // From before the session, so it isn't compared with itself.
        val keepUp = KeepUp.ofDrills(drills, store.usualCornerSpeeds(startedAt))
        return store.plans.finishSession(played, completed, drills.map { it.finishedAtMillis }, keepUp, now())
    }

    /** The End button. A tap by mistake would cost the session, so it pauses and asks. */
    fun askToEnd() {
        if (run?.stage != PlanStage.DRILLS) return
        if (!controller.uiState.session.isPaused) controller.togglePause()
        run = run?.copy(askingToEnd = true)
    }

    /** The answer to [askToEnd]. "No" leaves the drills paused, for the player to resume when ready. */
    fun answerEnd(end: Boolean) {
        run = run?.copy(askingToEnd = false)
        if (end) controller.endDrill()
    }

    fun showSummary() {
        run = run?.takeIf { it.stage == PlanStage.COOL_DOWN }?.copy(stage = PlanStage.SUMMARY) ?: return
    }

    fun close() {
        if (run?.stage != PlanStage.DRILLS) run = null
    }

    /** System Back: leaves the warm-up, pauses the drills and then asks, skips the cool-down, closes the summary. */
    fun onBack() {
        when (run?.stage) {
            PlanStage.DRILLS -> if (controller.uiState.session.isPaused) askToEnd() else controller.togglePause()
            PlanStage.COOL_DOWN -> showSummary()
            else -> close()
        }
    }

    /** Forgets the session without recording it ("Reset all app data"). Call it before the drill engine's reset. */
    fun reset() {
        run = null
    }
}

/** The active plan with its sessions so far, oldest first. */
data class ActivePlan(val enrollment: PlanEnrollment, val logs: List<PlanSessionLog>) {
    /** The local day of the latest session, completed or not. */
    fun lastSessionDay(tz: UtcOffsetAt): Long? = logs.maxOfOrNull { it.finishedAtMillis }?.let { LocalDays.epochDay(it, tz) }

    /** The day the next session is planned for: [today] or later. */
    fun nextDay(today: Long, tz: UtcOffsetAt): Long? = PlanSchedule.nextDay(today, enrollment.weekdays, lastSessionDay(tz))
}

@OptIn(ExperimentalCoroutinesApi::class)
internal fun TrainingPlanRepository.observeActivePlan(): Flow<ActivePlan?> = observeActive().flatMapLatest { active ->
    if (active == null) flowOf(null) else observeLogs(active.id).map { ActivePlan(active, it) }
}

/** The app's training plan session, and the plan's reminder. */
object TrainingPlanSession {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var reminderJob: Job? = null

    val runner: PlanSessionRunner by lazy { PlanSessionRunner(DrillSession.controller, scope, { DatabaseProvider.repository }) }

    /**
     * Keeps the phone's reminder in step with the stored plan for as long as the app runs: after a session, a
     * change of days, a restored backup, or a new plan. Call it at start-up, once the database is open.
     */
    fun startReminders() {
        val plans = DatabaseProvider.repository?.plans ?: return
        if (reminderJob?.isActive == true) return
        reminderJob = scope.launch {
            plans.observeActivePlan()
                .distinctUntilChanged()
                .catch { logWarning("PlanSession", "Unable to read the training plan: ${it.message}") }
                .collect { ReminderScheduler.setPlanReminder(it?.enrollment?.reminder(it.lastSessionDay(UtcOffsetAt.device))) }
        }
    }
}
