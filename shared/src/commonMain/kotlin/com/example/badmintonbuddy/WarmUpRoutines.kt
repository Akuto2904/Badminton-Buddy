package com.example.badmintonbuddy

const val WARM_UP_DESTINATION = "Warm-Up & Stretches"

enum class RoutinePhase(val label: String) {
    WARM_UP("Warm-Up"),
    COOL_DOWN("Cool-Down")
}

data class WarmUpExercise(
    val id: String,
    val name: String,
    val focus: String,
    /** Human-readable prescription, e.g. "2 × 10 each leg" or "30 s each side". */
    val prescription: String,
    /** Length of the optional follow-along countdown. */
    val timerSeconds: Int,
    val cues: List<String>
)

data class WarmUpRoutine(
    val phase: RoutinePhase,
    val title: String,
    val summary: String,
    val exercises: List<WarmUpExercise>
) {
    val totalSeconds: Int get() = exercises.sumOf { it.timerSeconds }
}

/** The built-in warm-up and cool-down. */
object WarmUpRoutines {
    val dynamicWarmUp = WarmUpRoutine(
        phase = RoutinePhase.WARM_UP,
        title = "Dynamic Pre-Match Warm-Up",
        summary = "Raise heart rate and mobilise joints before training or a match.",
        exercises = listOf(
            WarmUpExercise(
                "wu-jog", "Court jog & skip", "Whole body, ankles, heart rate",
                "2 laps jog + 2 laps skip", 120,
                listOf(
                    "Jog the court perimeter on the balls of your feet.",
                    "Switch to high skips, driving the knee up.",
                    "Add side-steps along the baselines."
                )
            ),
            WarmUpExercise(
                "wu-leg-swings", "Leg swings", "Hips, hamstrings, adductors",
                "10 forward/back + 10 side-to-side each leg", 60,
                listOf(
                    "Hold the net post or wall for balance.",
                    "Swing from the hip with a relaxed knee.",
                    "Gradually increase range; keep the torso tall."
                )
            ),
            WarmUpExercise(
                "wu-lunge-twist", "Lunges with twist", "Quads, glutes, thoracic spine",
                "2 × 8 each leg", 60,
                listOf(
                    "Step forward into a lunge, front knee over the ankle.",
                    "Rotate your chest toward the front leg.",
                    "Return to centre and push back to standing."
                )
            ),
            WarmUpExercise(
                "wu-shoulder-circles", "Shoulder & arm circles", "Shoulders, rotator cuff",
                "10 forward + 10 backward, small to large", 45,
                listOf(
                    "Start with small circles, arms straight out.",
                    "Grow into full-range circles over the head.",
                    "Finish with racket-arm overhead swings."
                )
            ),
            WarmUpExercise(
                "wu-split-step", "Split-step activations", "Calves, ankles, reaction",
                "3 × 10 split-steps + first move", 60,
                listOf(
                    "Small hop as an imagined opponent strikes.",
                    "Land on the balls of the feet, shoulder-width apart.",
                    "Explode into a first step toward a random corner."
                )
            )
        )
    )

    val coolDown = WarmUpRoutine(
        phase = RoutinePhase.COOL_DOWN,
        title = "Post-Session Cool-Down & Static Stretches",
        summary = "Bring heart rate down and restore muscle length after playing.",
        exercises = listOf(
            WarmUpExercise(
                "cd-calves", "Calf stretch", "Gastrocnemius, soleus, Achilles",
                "30 s each leg", 60,
                listOf(
                    "Hands on a wall, back leg straight, heel down.",
                    "Lean forward until you feel the calf stretch.",
                    "Bend the back knee slightly to target the soleus."
                )
            ),
            WarmUpExercise(
                "cd-hamstrings", "Standing hamstring stretch", "Hamstrings, lower back",
                "30 s each leg", 60,
                listOf(
                    "Place one heel forward, toes up.",
                    "Hinge at the hips with a flat back.",
                    "Avoid bouncing; breathe slowly."
                )
            ),
            WarmUpExercise(
                "cd-hip-quad", "Hip flexor & quad stretch", "Hip flexors, quadriceps",
                "30 s each side", 60,
                listOf(
                    "Kneel in a half-lunge, back knee on the floor.",
                    "Tuck the pelvis and shift hips gently forward.",
                    "Optionally hold the back foot to deepen the quad stretch."
                )
            ),
            WarmUpExercise(
                "cd-forearm", "Forearm & wrist flexors", "Wrist flexors/extensors, grip",
                "20 s each direction, each arm", 80,
                listOf(
                    "Extend the arm, palm up; gently pull fingers back.",
                    "Flip palm down and press the hand toward you.",
                    "Keep the elbow straight and shoulders relaxed."
                )
            ),
            WarmUpExercise(
                "cd-shoulder", "Posterior shoulder & rotator cuff", "Posterior deltoid, rotator cuff",
                "30 s each arm", 60,
                listOf(
                    "Bring the racket arm across the chest.",
                    "Press it toward you with the other forearm above the elbow.",
                    "Keep the shoulder down, away from the ear."
                )
            )
        )
    )

    val all: List<WarmUpRoutine> = listOf(dynamicWarmUp, coolDown)

    fun forPhase(phase: RoutinePhase): WarmUpRoutine = all.first { it.phase == phase }
}

/** Countdown state for the single exercise currently being followed along. */
data class ExerciseTimerState(
    val exerciseId: String? = null,
    val remainingSeconds: Int = 0,
    val isRunning: Boolean = false
) {
    val isFinished: Boolean get() = exerciseId != null && remainingSeconds == 0
}

/** Pure timer rules so the countdown logic is unit-testable without coroutines. */
object ExerciseTimerRules {
    fun start(exercise: WarmUpExercise) =
        ExerciseTimerState(exercise.id, exercise.timerSeconds.coerceAtLeast(0), exercise.timerSeconds > 0)

    fun tick(state: ExerciseTimerState): ExerciseTimerState {
        if (!state.isRunning) return state
        val remaining = (state.remainingSeconds - 1).coerceAtLeast(0)
        return state.copy(remainingSeconds = remaining, isRunning = remaining > 0)
    }

    fun pause(state: ExerciseTimerState) = state.copy(isRunning = false)

    fun resume(state: ExerciseTimerState) =
        state.copy(isRunning = state.exerciseId != null && state.remainingSeconds > 0)

    fun next(routine: WarmUpRoutine, currentId: String?): WarmUpExercise? {
        val index = routine.exercises.indexOfFirst { it.id == currentId }
        return if (index < 0) null else routine.exercises.getOrNull(index + 1)
    }

    fun format(seconds: Int): String = formatDuration(seconds)
}
