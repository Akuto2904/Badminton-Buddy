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
    val groupMode: Boolean = false
) {
    fun validated() = copy(splitStepLeadMillis = DrillTiming.clampSplitStepLeadMillis(splitStepLeadMillis))
}

/** One spoken clip. [id] is also its file name in the cache. */
data class CuePhrase(val id: String, val text: String)

/** Everything a drill can say. Change [VERSION] when a text changes, so cached clips are rendered again. */
object CuePhrases {
    const val VERSION = 1
    private const val MAX_SET = 10

    /** Numbers run left to right, front to back: 1 = front left … 6 = rear right. */
    fun number(direction: CourtDirection): Int = direction.ordinal + 1

    fun spokenName(direction: CourtDirection): String = when (direction) {
        CourtDirection.FRONT_LEFT -> "Front left"
        CourtDirection.FRONT_RIGHT -> "Front right"
        CourtDirection.MIDDLE_LEFT -> "Middle left"
        CourtDirection.MIDDLE_RIGHT -> "Middle right"
        CourtDirection.BACK_LEFT -> "Rear left"
        CourtDirection.BACK_RIGHT -> "Rear right"
    }

    private val numberWords = listOf("One", "Two", "Three", "Four", "Five", "Six")
    private val names = CourtDirection.entries.associateWith { CuePhrase("corner_${it.name.lowercase()}", spokenName(it)) }
    private val numbers = CourtDirection.entries.associateWith { CuePhrase("number_${number(it)}", numberWords[it.ordinal]) }
    private val sets = (2..MAX_SET).associateWith { CuePhrase("set_$it", "Set $it") }
    private val nextSet = CuePhrase("set_next", "Next set")

    val GET_READY = CuePhrase("get_ready", "Get ready")
    val REST = CuePhrase("rest", "Rest. ${DrillRules.REST_SECONDS} seconds")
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

    fun set(number: Int): CuePhrase = sets[number] ?: nextSet

    val ALL: List<CuePhrase> = names.values + numbers.values + sets.values +
        listOf(nextSet, GET_READY, REST, PAUSED, RESUMING, COMPLETE, ENDED)
}
