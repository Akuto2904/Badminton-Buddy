package com.example.badmintonbuddy

/**
 * Speeds are only compared where the moves are alike. A step to the net and a run to the back corner reach
 * different speeds, so a different mix of corners would look like getting faster or slower.
 */
object LikeForLike {
    /** Drills are alike when they train the same corners. Null when they weren't recorded. */
    fun corners(drill: TrainingSessionDetail): Set<CourtDirection>? = drill.directions.toSet().takeIf { it.isNotEmpty() }

    /** The average speed [before] and [after], over the corners that both have at least [minMoves] measured moves to. */
    data class Change(val before: Float, val after: Float)

    /** Every shared corner counts the same, however often it was called. Null without one. */
    fun change(before: List<TrainingSessionDetail>, after: List<TrainingSessionDetail>, minMoves: Int = ProgressStats.MIN_CORNER_MOVES): Change? {
        val (first, second) = averages(before, minMoves) to averages(after, minMoves)
        val shared = first.keys intersect second.keys
        if (shared.isEmpty()) return null
        return Change(
            shared.map { first.getValue(it) }.average().toFloat(),
            shared.map { second.getValue(it) }.average().toFloat()
        )
    }

    private fun averages(drills: List<TrainingSessionDetail>, minMoves: Int): Map<CourtDirection, Double> =
        drills.flatMap { it.perDirection }.filter { it.moves > 0 && it.averageMs > 0f }.groupBy { it.direction }
            .filterValues { rows -> rows.sumOf { it.moves } >= minMoves }
            .mapValues { (_, rows) -> rows.sumOf { it.averageMs.toDouble() * it.moves } / rows.sumOf { it.moves } }
}

private val ROW_NAMES = listOf("Front", "Middle", "Back")

/** The corners a drill trains, in a few words: "All corners", "Front and back" or "Front-Left, Back-Right". */
internal fun cornerSetText(corners: Set<CourtDirection>, naming: CornerNaming = CornerNaming()): String {
    val rows = corners.groupBy { it.row }
    return when {
        corners.size == CourtDirection.entries.size -> "All corners"
        rows.values.all { it.size == 2 } -> rows.keys.sorted().mapIndexed { i, row -> ROW_NAMES[row].let { if (i == 0) it else it.lowercase() } }.joinToString(" and ")
        else -> corners.sorted().joinToString { naming.name(it) }
    }
}
