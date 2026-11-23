package com.example.badmintonbuddy

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WarmUpRoutinesTest {
    @Test
    fun bothPhasesHaveCompleteRoutines() {
        RoutinePhase.entries.forEach { phase ->
            val routine = WarmUpRoutines.forPhase(phase)
            assertTrue(routine.exercises.isNotEmpty())
            routine.exercises.forEach {
                assertTrue(it.timerSeconds > 0, "${it.id} needs a timer")
                assertTrue(it.cues.isNotEmpty(), "${it.id} needs form cues")
                assertTrue(it.focus.isNotBlank() && it.prescription.isNotBlank())
            }
        }
    }

    @Test
    fun exerciseIdsAreUnique() {
        val ids = WarmUpRoutines.all.flatMap { r -> r.exercises.map { it.id } }
        assertEquals(ids.size, ids.toSet().size)
    }

    @Test
    fun timerCountsDownAndStopsAtZero() {
        val exercise = WarmUpRoutines.dynamicWarmUp.exercises.first().copy(timerSeconds = 2)
        var state = ExerciseTimerRules.start(exercise)
        assertTrue(state.isRunning)
        state = ExerciseTimerRules.tick(state)
        assertEquals(1, state.remainingSeconds)
        state = ExerciseTimerRules.tick(state)
        assertEquals(0, state.remainingSeconds)
        assertFalse(state.isRunning)
        assertTrue(state.isFinished)
        assertEquals(state, ExerciseTimerRules.tick(state))
    }

    @Test
    fun pausedTimerDoesNotTickAndResumes() {
        val exercise = WarmUpRoutines.coolDown.exercises.first()
        val paused = ExerciseTimerRules.pause(ExerciseTimerRules.start(exercise))
        assertEquals(paused, ExerciseTimerRules.tick(paused))
        assertTrue(ExerciseTimerRules.resume(paused).isRunning)
        assertFalse(ExerciseTimerRules.resume(ExerciseTimerState()).isRunning)
    }

    @Test
    fun nextAdvancesThroughRoutineAndEndsAtLast() {
        val routine = WarmUpRoutines.dynamicWarmUp
        assertEquals(routine.exercises[1], ExerciseTimerRules.next(routine, routine.exercises[0].id))
        assertNull(ExerciseTimerRules.next(routine, routine.exercises.last().id))
        assertNull(ExerciseTimerRules.next(routine, null))
    }

    @Test
    fun formatsMinutesAndSeconds() {
        assertEquals("1:05", ExerciseTimerRules.format(65))
        assertEquals("0:00", ExerciseTimerRules.format(-3))
    }
}
