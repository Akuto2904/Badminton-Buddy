package com.example.badmintonbuddy

/**
 * The sounds of the warm-up and the cool-down, so nobody has to watch the phone: the name of each exercise,
 * the last seconds counted down, and the end. They are spoken also when drills only beep, because a beep can't
 * say which exercise is next. Without spoken clips they are beeps and ticks.
 */
class RoutineCues internal constructor(
    private val sounds: DrillSounds = PlatformDrillSounds,
    private val settings: () -> DrillCueSettings = { SettingsRepository.drillCues.value },
    private val audioEnabled: () -> Boolean = { SettingsRepository.audioEnabled.value }
) {
    /** Loads the clips. The first time they are made by the phone's voice, which takes a few seconds. */
    suspend fun prepare() {
        if (!audioEnabled()) return
        sounds.prepareTick()
        // With the clips drills use, so those don't have to load again for the drill that follows.
        sounds.prepare(CuePhrases.packsFor(settings()) + CuePack.ROUTINES)
    }

    fun exercise(exercise: WarmUpExercise) = say(CuePhrases.exercise(exercise))

    /** One second of an exercise. Silent until the last few. */
    fun countDown(secondsLeft: Int) {
        if (!audioEnabled() || secondsLeft !in 1..COUNTED_SECONDS) return
        val number = CuePhrases.countdown(secondsLeft)
        if (number == null || !play(number)) sounds.tick()
    }

    /** The end of an exercise that nothing follows by itself. */
    fun exerciseDone() = say(CuePhrases.EXERCISE_DONE)

    fun routineDone(phase: RoutinePhase) = say(CuePhrases.routineDone(phase))

    private fun say(phrase: CuePhrase) {
        if (audioEnabled() && !play(phrase)) sounds.beep()
    }

    private fun play(phrase: CuePhrase) = sounds.play(phrase, 1f, 1f, settings().lowerMusic)

    companion object {
        const val COUNTED_SECONDS = 3
    }
}
