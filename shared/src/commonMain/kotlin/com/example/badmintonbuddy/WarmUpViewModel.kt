package com.example.badmintonbuddy

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** The chosen routine and its exercise timer. */
class WarmUpViewModel(
    startPhase: RoutinePhase = RoutinePhase.WARM_UP,
    private val cues: RoutineCues = RoutineCues()
) : ViewModel() {
    var phase by mutableStateOf(startPhase)
        private set
    var timer by mutableStateOf(ExerciseTimerState())
        private set
    /** When on, finishing one exercise automatically starts the next for hands-free follow-along. */
    var autoAdvance by mutableStateOf(true)
        private set

    val routine: WarmUpRoutine get() = WarmUpRoutines.forPhase(phase)

    /** The last exercise has been done. */
    val isOver: Boolean get() = timer.isFinished && next == null

    private var tickJob: Job? = null

    init {
        viewModelScope.launch { cues.prepare() }
    }

    fun selectPhase(newPhase: RoutinePhase) {
        if (newPhase == phase) return
        stopTimer()
        phase = newPhase
    }

    fun toggleAutoAdvance() {
        autoAdvance = !autoAdvance
    }

    /** The exercise the timer is on, or null when nothing has been started. */
    val current: WarmUpExercise? get() = routine.exercises.firstOrNull { it.id == timer.exerciseId }
    val next: WarmUpExercise? get() = ExerciseTimerRules.next(routine, timer.exerciseId)

    fun start(exercise: WarmUpExercise) {
        timer = ExerciseTimerRules.start(exercise)
        cues.exercise(exercise)
        runTicker()
    }

    fun pause() {
        tickJob?.cancel()
        timer = ExerciseTimerRules.pause(timer)
    }

    fun resume() {
        timer = ExerciseTimerRules.resume(timer)
        runTicker()
    }

    fun stopTimer() {
        tickJob?.cancel()
        timer = ExerciseTimerState()
    }

    private fun runTicker() {
        tickJob?.cancel()
        if (!timer.isRunning) return
        tickJob = viewModelScope.launch {
            while (timer.isRunning) {
                delay(1_000)
                timer = ExerciseTimerRules.tick(timer)
                cues.countDown(timer.remainingSeconds)
            }
            val following = next
            when {
                following == null -> cues.routineDone(phase)
                autoAdvance -> start(following)
                else -> cues.exerciseDone()
            }
        }
    }
}
