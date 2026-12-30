package com.example.badmintonbuddy

/**
 * A pattern being built. Every change returns a new draft; [Step.key] stays with a step as it moves, so the
 * list keeps screen-reader focus on it.
 */
data class PatternDraft(
    val name: String = "",
    val description: String = "",
    val steps: List<Step> = emptyList(),
    private val nextKey: Int = 0
) {
    data class Step(val key: Int, val step: PatternStep)

    val patternSteps: List<PatternStep> get() = steps.map { it.step }
    val isFull: Boolean get() = steps.size >= PatternRules.MAX_STEPS

    fun withName(text: String) = copy(name = PatternRules.cut(text, PatternRules.MAX_NAME))
    fun withDescription(text: String) = copy(description = PatternRules.cut(text, PatternRules.MAX_DESCRIPTION))

    fun add(corner: CourtDirection, shot: ShotType? = null): PatternDraft =
        if (isFull) this else copy(steps = steps + Step(nextKey, PatternStep(corner, shot)), nextKey = nextKey + 1)

    fun remove(index: Int): PatternDraft =
        if (index !in steps.indices) this else copy(steps = steps.filterIndexed { i, _ -> i != index })

    /** Moves the step at [index] by [by] places; ignored past either end. */
    fun move(index: Int, by: Int): PatternDraft {
        val target = index + by
        if (index !in steps.indices || target !in steps.indices) return this
        return copy(steps = steps.toMutableList().apply { add(target, removeAt(index)) })
    }

    /** Null means no shot; a shot that isn't played from that corner is ignored. */
    fun setShot(index: Int, shot: ShotType?): PatternDraft {
        val changed = steps.getOrNull(index)?.step?.copy(shot = shot)?.takeIf { it.isValid } ?: return this
        return copy(steps = steps.mapIndexed { i, step -> if (i == index) step.copy(step = changed) else step })
    }

    fun sameContent(other: PatternDraft) =
        name == other.name && description == other.description && patternSteps == other.patternSteps

    /** For saved instance state. */
    fun toSaved(): List<String> = listOf(name, description, PatternRules.encodeSteps(patternSteps))

    companion object {
        fun of(name: String, description: String, steps: List<PatternStep>) = PatternDraft(
            name, description, steps.mapIndexed { index, step -> Step(index, step) }, steps.size
        )

        fun fromSaved(saved: List<String>) =
            of(saved[0], saved[1], PatternRules.decodeSteps(saved[2]).orEmpty())
    }
}
