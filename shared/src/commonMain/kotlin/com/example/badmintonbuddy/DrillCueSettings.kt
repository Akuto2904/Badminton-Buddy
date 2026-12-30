package com.example.badmintonbuddy

/** What a drill plays when a corner is called. */
enum class CueStyle(val label: String) {
    BEEP("Beep"),
    CORNER_NAMES("Corner names"),
    NUMBERS("Numbers");

    val spoken: Boolean get() = this != BEEP

    companion object {
        fun fromName(name: String?): CueStyle = entries.firstOrNull { it.name == name } ?: BEEP
    }
}

/** How drills call corners and behave with the screen off. Saved on the phone and included in backups. */
data class DrillCueSettings(
    val cueStyle: CueStyle = CueStyle.BEEP,
    /** Left-side corners in the left channel, right-side corners in the right (for headphones). */
    val earPanning: Boolean = false,
    /** Short tick before each call, so the split step is timed to the call. */
    val splitStepEnabled: Boolean = false,
    val splitStepLeadMillis: Long = DrillTiming.DEFAULT_SPLIT_STEP_LEAD_MILLIS,
    /** Ask other apps to dip their volume while a call is spoken. */
    val lowerMusic: Boolean = true,
    val keepScreenOn: Boolean = true,
    /** Phone on a stand or speaker: bigger cues, no movement sensor or speed figures. */
    val groupMode: Boolean = false,
    /** Call a shot with each corner: a sensible one in random drills, the step's own in patterns. */
    val callShots: Boolean = false,
    val handedness: Handedness = Handedness.RIGHT,
    val cornerLabels: CornerLabels = CornerLabels.LEFT_RIGHT,
    /** Shows fakes in red with a question mark, for learning them. Otherwise a fake looks like any other call. */
    val markFakes: Boolean = false,
    /** From Start to the first call. */
    val countdownSeconds: Int = DrillTiming.DEFAULT_COUNTDOWN_SECONDS
) {
    val naming: CornerNaming get() = CornerNaming(cornerLabels, handedness)

    /** The countdown when the player carries on by hand: after a pause or a skipped rest. */
    val resumeCountdownSeconds: Int get() = minOf(countdownSeconds, DrillTiming.RESUME_COUNTDOWN_SECONDS)

    fun validated() = copy(
        splitStepLeadMillis = DrillTiming.clampSplitStepLeadMillis(splitStepLeadMillis),
        countdownSeconds = countdownSeconds.coerceIn(DrillTiming.MIN_COUNTDOWN_SECONDS, DrillTiming.MAX_COUNTDOWN_SECONDS)
    )
}

/** One spoken clip. [id] is also its file name in the cache. */
data class CuePhrase(val id: String, val text: String)

/**
 * Clips that are rendered and loaded together. [CORE] is always there; the others only when the settings
 * use them, so turning nothing on keeps the first render as short as it was.
 */
enum class CuePack {
    CORE,
    /** "Front forehand": corners with forehand/backhand labels. */
    SIDES,
    /** "Back left, smash" */
    CORNER_SHOTS,
    /** "Back forehand, smash" */
    SIDE_SHOTS,
    /** "Five, smash" */
    NUMBER_SHOTS,
    /** The exercises of the warm-up and the cool-down. */
    ROUTINES;

    val phrases: List<CuePhrase> get() = CuePhrases.pack(this)
}

/** Everything a drill can say, in the words the screen uses. Change [VERSION] when a text changes, so cached clips are rendered again. */
object CuePhrases {
    const val VERSION = 2
    private const val MAX_SET = 10

    /** Numbers run left to right, front to back: 1 = front left … 6 = back right. */
    fun number(direction: CourtDirection): Int = direction.ordinal + 1

    fun spokenName(direction: CourtDirection): String = when (direction) {
        CourtDirection.FRONT_LEFT -> "Front left"
        CourtDirection.FRONT_RIGHT -> "Front right"
        CourtDirection.MIDDLE_LEFT -> "Middle left"
        CourtDirection.MIDDLE_RIGHT -> "Middle right"
        CourtDirection.BACK_LEFT -> "Back left"
        CourtDirection.BACK_RIGHT -> "Back right"
    }

    private val numberWords = listOf("One", "Two", "Three", "Four", "Five", "Six")
    private val names = CourtDirection.entries.associateWith { CuePhrase("corner_${it.name.lowercase()}", spokenName(it)) }
    private val numbers = CourtDirection.entries.associateWith { CuePhrase("number_${number(it)}", numberWords[it.ordinal]) }
    private val sets = (2..MAX_SET).associateWith { CuePhrase("set_$it", "Set $it") }
    private val nextSet = CuePhrase("set_next", "Next set")

    val GET_READY = CuePhrase("get_ready", "Get ready")
    val REST = CuePhrase("rest", "Rest. ${DrillRules.REST_SECONDS} seconds")
    private val REST_ONLY = CuePhrase("rest_only", "Rest")
    val PAUSED = CuePhrase("paused", "Paused")
    val RESUMING = CuePhrase("resuming", "Resuming")
    val COMPLETE = CuePhrase("complete", "Drill complete")
    val ENDED = CuePhrase("ended", "Drill ended")

    /** The call for a corner, or null when [style] only beeps. */
    fun corner(direction: CourtDirection, style: CueStyle): CuePhrase? = when (style) {
        CueStyle.BEEP -> null
        CueStyle.CORNER_NAMES -> names.getValue(direction)
        CueStyle.NUMBERS -> numbers.getValue(direction)
    }

    /** The rests of a training plan have other lengths, which only the screen says. */
    fun rest(seconds: Int): CuePhrase = if (seconds == DrillRules.REST_SECONDS) REST else REST_ONLY

    fun set(number: Int): CuePhrase = sets[number] ?: nextSet

    /** "Five" … "One" before the first call. Shares its clips with the corner numbers. */
    fun countdown(secondsLeft: Int): CuePhrase? = numbers.values.elementAtOrNull(secondsLeft - 1)

    /** Every phrase of [CuePack.CORE]. */
    val ALL: List<CuePhrase> = names.values + numbers.values + sets.values +
        listOf(nextSet, GET_READY, REST, REST_ONLY, PAUSED, RESUMING, COMPLETE, ENDED)

    // --- Warm-up and cool-down ---

    private val exercises = WarmUpRoutines.all.flatMap { it.exercises }
        .associate { it.id to CuePhrase("exercise_${it.id.replace('-', '_')}", it.name.replace("&", "and")) }
    private val routinesDone = RoutinePhase.entries.associateWith { CuePhrase("done_${it.name.lowercase()}", "${it.label} done") }
    val EXERCISE_DONE = CuePhrase("exercise_done", "Done")

    fun exercise(exercise: WarmUpExercise): CuePhrase = exercises.getValue(exercise.id)
    fun routineDone(phase: RoutinePhase): CuePhrase = routinesDone.getValue(phase)

    // --- Forehand/backhand names and shots ---

    private val rows = listOf("Front", "Middle", "Back")

    /** Forehand/backhand clips are named by side, so they don't depend on the player's handedness. */
    private fun sideId(row: Int, forehand: Boolean) = "side_${rows[row].lowercase()}_${if (forehand) "forehand" else "backhand"}"
    private fun sideText(row: Int, forehand: Boolean) = "${rows[row]} ${if (forehand) "forehand" else "backhand"}"

    private val sides = rows.indices.flatMap { row ->
        listOf(true, false).map { CuePhrase(sideId(row, it), sideText(row, it)) }
    }.associateBy { it.id }

    private fun withShot(corner: CuePhrase, shot: ShotType) =
        CuePhrase("${corner.id}_${shot.name.lowercase()}", "${corner.text}, ${shot.label.lowercase()}")

    private fun side(direction: CourtDirection, naming: CornerNaming) =
        sides.getValue(sideId(direction.row, naming.isForehand(direction)))

    /** Spoken corner name with the player's labels: "Back left" or "Back forehand". */
    fun spokenName(direction: CourtDirection, naming: CornerNaming): String = when (naming.labels) {
        CornerLabels.LEFT_RIGHT -> spokenName(direction)
        CornerLabels.FOREHAND_BACKHAND -> side(direction, naming).text
    }

    /**
     * Calls for a corner, best first: with its [shot], with the player's labels, then the plain corner.
     * The later ones are used while the clips of a pack aren't ready. Empty when the style only beeps.
     */
    fun calls(direction: CourtDirection, shot: ShotType?, settings: DrillCueSettings): List<CuePhrase> {
        val plain = corner(direction, settings.cueStyle) ?: return emptyList()
        val named = if (settings.cueStyle == CueStyle.CORNER_NAMES && settings.cornerLabels == CornerLabels.FOREHAND_BACKHAND) {
            side(direction, settings.naming)
        } else plain
        return listOfNotNull(shot?.let { withShot(named, it) }, named, plain).distinct()
    }

    /** The packs a drill with these [settings] needs. */
    fun packsFor(settings: DrillCueSettings): Set<CuePack> = buildSet {
        add(CuePack.CORE)
        val bySide = settings.cornerLabels == CornerLabels.FOREHAND_BACKHAND
        when (settings.cueStyle) {
            CueStyle.BEEP -> Unit
            CueStyle.CORNER_NAMES -> {
                if (bySide) add(CuePack.SIDES)
                if (settings.callShots) add(if (bySide) CuePack.SIDE_SHOTS else CuePack.CORNER_SHOTS)
            }
            CueStyle.NUMBERS -> if (settings.callShots) add(CuePack.NUMBER_SHOTS)
        }
    }

    internal fun pack(pack: CuePack): List<CuePhrase> = when (pack) {
        CuePack.CORE -> ALL
        CuePack.SIDES -> sides.values.toList()
        CuePack.CORNER_SHOTS -> cornerShots(names::getValue)
        CuePack.NUMBER_SHOTS -> cornerShots(numbers::getValue)
        CuePack.ROUTINES -> exercises.values + routinesDone.values + EXERCISE_DONE
        CuePack.SIDE_SHOTS -> cornerShots { side(it, CornerNaming(CornerLabels.FOREHAND_BACKHAND)) }
    }

    private fun cornerShots(phrase: (CourtDirection) -> CuePhrase) = CourtDirection.entries.flatMap { corner ->
        ShotType.forCorner(corner).map { withShot(phrase(corner), it) }
    }
}
