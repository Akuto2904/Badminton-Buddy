package com.example.badmintonbuddy

/** Keeps a drill going with the screen off or the app in the background ("pocket mode"). */
interface DrillBackground {
    /** Null where pocket mode works; otherwise the message to show instead. */
    val unavailableMessage: String?

    /** The drill is running. Called at the start, on resume, and again on every cue and rest second. */
    fun running()

    /** The drill is paused: keep the notification, let the phone sleep. */
    fun paused()

    /** The drill is over, for any reason. Safe to call repeatedly. */
    fun ended()
}

expect object PlatformDrillBackground : DrillBackground

/** The movement sensor as the drill engine sees it, so tests can replace it. */
internal interface DrillMotionSensor {
    val isAvailable: Boolean
    /** Now, on the clock of the timestamps given to `onMotion`. */
    fun clockMillis(): Long
    fun start(onPulse: () -> Unit, onSpeed: (Float) -> Unit, onMotion: (Float, Long) -> Unit)
    fun stop()
}

internal object PhoneMotionSensor : DrillMotionSensor {
    override val isAvailable: Boolean get() = MovementSensor.isAvailable
    override fun clockMillis(): Long = MovementSensor.clockMillis()
    override fun start(onPulse: () -> Unit, onSpeed: (Float) -> Unit, onMotion: (Float, Long) -> Unit) =
        MovementSensor.start(onPulse, onSpeed, onMotion)
    override fun stop() = MovementSensor.stop()
}

/** Title and progress line of the drill notification. */
internal data class DrillNotificationText(val title: String, val text: String)

/**
 * How far a drill has got, for a progress bar with a part for each set. Null for an Endless drill, which has
 * no end to move towards.
 */
internal data class DrillLiveProgress(
    val sets: Int,
    /** Reps or seconds in a set. */
    val perSet: Int,
    val done: Int,
    /** The few characters Android 16 shows in the status bar: "12/20", "1:05", "Paused". */
    val chip: String
) {
    companion object {
        /** Android always shows a chip this short in full. */
        private const val CHIP_LENGTH = 6

        fun of(state: FootworkUiState): DrillLiveProgress? {
            val session = state.session
            val config = state.config
            val (perSet, doneThisSet, count) = when (config.goalMode) {
                DrillGoalMode.REPS -> Triple(config.targetReps, session.currentSetReps, "${session.currentSetReps}/${config.targetReps}")
                DrillGoalMode.TIME -> Triple(
                    config.targetDurationSeconds,
                    config.targetDurationSeconds - session.timeRemainingSeconds,
                    formatDuration(session.timeRemainingSeconds)
                )
                DrillGoalMode.CONTINUOUS -> return null
            }
            val sets = config.totalSets.coerceAtLeast(1)
            val length = perSet.coerceAtLeast(1)
            return DrillLiveProgress(
                sets = sets,
                perSet = length,
                done = ((session.currentSet - 1) * length + doneThisSet.coerceIn(0, length)).coerceIn(0, sets * length),
                chip = when {
                    session.isPaused -> "Paused"
                    session.isResting -> "Rest"
                    count.length > CHIP_LENGTH -> "${session.currentSetReps}"
                    else -> count
                }
            )
        }
    }
}

internal fun drillNotificationText(state: FootworkUiState): DrillNotificationText {
    val session = state.session
    val config = state.config
    // Between two drills of a plan the next one is at its first set.
    val block = session.block?.let { "Drill ${it.number} of ${it.count} • " }.orEmpty()
    val set = block + "Set ${session.currentSet.coerceAtLeast(1)} of ${config.totalSets}"
    val progress = when (config.goalMode) {
        DrillGoalMode.REPS -> "$set • Rep ${session.currentSetReps} of ${config.targetReps}"
        DrillGoalMode.TIME -> "$set • ${formatDuration(session.timeRemainingSeconds)} left • Rep ${session.currentSetReps}"
        DrillGoalMode.CONTINUOUS -> "Rep ${session.currentSetReps}"
    }
    return when {
        session.isPaused -> DrillNotificationText("Footwork drill paused", progress)
        session.countdownSeconds != null -> DrillNotificationText("Footwork drill starting", progress)
        session.isResting -> DrillNotificationText(
            "Rest • ${session.restTimeRemaining} s",
            if (session.isBlockRest) session.block?.let { "Next: drill ${it.number} of ${it.count}" }.orEmpty()
            else "Next: ${block.replaceFirstChar(Char::lowercase)}set ${session.currentSet + 1} of ${config.totalSets}"
        )
        else -> DrillNotificationText("Footwork drill running", progress)
    }
}
