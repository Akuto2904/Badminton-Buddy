package com.example.badmintonbuddy

import kotlin.random.Random

/** One move of a pattern. Without a [shot], only the corner is called. */
data class PatternStep(val corner: CourtDirection, val shot: ShotType? = null) {
    val isValid: Boolean get() = shot == null || shot.row == corner.row
}

/** A named footwork sequence. Built-in ones ship with the app; the player's own are in the database. */
data class DrillPattern(
    val id: String,
    val name: String,
    val description: String = "",
    val steps: List<PatternStep>,
    val builtIn: Boolean = false,
    /** Version of the step format (see [PatternRules.VERSION]). */
    val version: Int = PatternRules.VERSION
) {
    val corners: Set<CourtDirection> get() = steps.mapTo(LinkedHashSet()) { it.corner }

    fun sameDrill(other: DrillPattern) = name == other.name && description == other.description && steps == other.steps
}

/** Limits, checks and the stored form of footwork patterns. */
object PatternRules {
    const val VERSION = 1
    const val MAX_STEPS = 60
    const val MAX_NAME = 40
    const val MAX_DESCRIPTION = 120

    fun newId(random: Random = Random.Default): String =
        "user-" + random.nextLong().toULong().toString(16).padStart(16, '0')

    /** Tidies typed text: one line, no control characters, at most [max] characters. */
    fun cleanText(text: String, max: Int): String {
        val clean = text.map { if (it.isWhitespace()) ' ' else it }.filterNot(::isUnsafe).joinToString("").trim()
        return cut(clean, max).trim()
    }

    /** The first [max] characters of [text], never half of an emoji. */
    fun cut(text: String, max: Int): String {
        val cut = text.take(max)
        return if (cut.length < text.length && cut.lastOrNull()?.isHighSurrogate() == true) cut.dropLast(1) else cut
    }

    /** Control characters, and the invisible marks that can make text read in a different order. */
    fun isUnsafe(char: Char): Boolean =
        char.isISOControl() || char in '\u202A'..'\u202E' || char in '\u2066'..'\u2069' ||
            char == '\u2028' || char == '\u2029'

    /** What is wrong with a pattern, or null when it can be saved. */
    fun problem(name: String, description: String, steps: List<PatternStep>): String? = when {
        name.isBlank() -> "Give the pattern a name."
        name.length > MAX_NAME -> "The name can be up to $MAX_NAME characters."
        name.any(::isUnsafe) || description.any(::isUnsafe) -> "The name or description has characters that can't be shown."
        description.length > MAX_DESCRIPTION -> "The description can be up to $MAX_DESCRIPTION characters."
        steps.isEmpty() -> "Add at least one step."
        steps.size > MAX_STEPS -> "A pattern can have up to $MAX_STEPS steps."
        steps.any { !it.isValid } -> "A step has a shot that isn't played from that corner."
        else -> null
    }

    /** "Name", or "Name (2)", "Name (3)"… when taken (ignoring case), kept within [MAX_NAME]. */
    fun uniqueName(name: String, taken: Collection<String>): String {
        val used = taken.mapTo(HashSet()) { it.trim().lowercase() }
        if (name.trim().lowercase() !in used) return name
        var n = 2
        while (true) {
            val suffix = " ($n)"
            val candidate = cut(name, MAX_NAME - suffix.length).trimEnd() + suffix
            if (candidate.lowercase() !in used) return candidate
            n++
        }
    }

    /** "BACK_LEFT:SMASH,FRONT_LEFT", the form stored in the database and in backups. */
    fun encodeSteps(steps: List<PatternStep>): String =
        steps.joinToString(",") { step -> step.corner.name + (step.shot?.let { ":${it.name}" } ?: "") }

    /** Null when anything in [text] isn't a known corner or shot. */
    fun decodeSteps(text: String): List<PatternStep>? {
        if (text.isBlank()) return null
        return text.split(",").map { token ->
            val corner = CourtDirection.entries.firstOrNull { it.name == token.substringBefore(':') } ?: return null
            val shot = if (':' !in token) null else {
                ShotType.entries.firstOrNull { it.name == token.substringAfter(':') } ?: return null
            }
            PatternStep(corner, shot)
        }
    }

    /** Rebuilds a stored pattern; null when it isn't one this app version can play. */
    fun fromStored(id: String, name: String, description: String, steps: String, version: Long): DrillPattern? {
        if (version !in 1..VERSION) return null
        val decoded = decodeSteps(steps) ?: return null
        if (problem(name, description, decoded) != null) return null
        return DrillPattern(id, name, description, decoded, version = version.toInt())
    }
}

/** "4 steps: Front-Left net shot, Front-Right net shot, …" */
internal fun patternStepsText(steps: List<PatternStep>, naming: CornerNaming): String {
    val count = if (steps.size == 1) "1 step" else "${steps.size} steps"
    return "$count: " + steps.joinToString(", ") { naming.step(it.corner, it.shot) }
}
