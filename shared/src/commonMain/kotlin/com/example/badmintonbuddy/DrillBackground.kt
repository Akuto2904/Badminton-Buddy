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

internal fun drillNotificationText(state: FootworkUiState): DrillNotificationText {
    val session = state.session
    val config = state.config
    val set = "Set ${session.currentSet} of ${config.totalSets}"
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
            "Next: set ${session.currentSet + 1} of ${config.totalSets}"
        )
        else -> DrillNotificationText("Footwork drill running", progress)
    }
}
