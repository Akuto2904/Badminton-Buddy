package com.example.badmintonbuddy

import androidx.compose.ui.draw.rotate

/**
 * Representation of the six standard badminton court movement zones:
 * Front-Left, Front-Right, Middle-Left, Middle-Right, Back-Left, and Back-Right.
 *
 * @property displayName User-facing full name of the zone.
 * @property shortLabel Compact 2-letter abbreviation for space-constrained UI.
 * @property rotationDegrees Degree to rotate a North-pointing arrow (North = 0°)
 *                           towards this court zone from center base.
 * @property row Court depth row: 0 = Front (Net), 1 = Mid-court, 2 = Back (Baseline).
 * @property col Court side: 0 = Left side, 1 = Right side.
 */
enum class CourtDirection(
    val displayName: String,
    val shortLabel: String,
    val rotationDegrees: Float,
    val row: Int,
    val col: Int
) {
    FRONT_LEFT("Front-Left", "FL", -45f, 0, 0),
    FRONT_RIGHT("Front-Right", "FR", 45f, 0, 1),
    MIDDLE_LEFT("Middle-Left", "ML", -90f, 1, 0),
    MIDDLE_RIGHT("Middle-Right", "MR", 90f, 1, 1),
    BACK_LEFT("Back-Left", "BL", -135f, 2, 0),
    BACK_RIGHT("Back-Right", "BR", 135f, 2, 1);

    /** The corner at the same depth on the other side. */
    val opposite: CourtDirection get() = entries.first { it.row == row && it.col != col }

    companion object {
        /** All six court zones. */
        val ALL: Set<CourtDirection> = entries.toSet()

        /** Only the left side zones (Front-Left, Middle-Left, Back-Left). */
        val LEFT_SIDE: Set<CourtDirection> = setOf(FRONT_LEFT, MIDDLE_LEFT, BACK_LEFT)

        /** Only the right side zones (Front-Right, Middle-Right, Back-Right). */
        val RIGHT_SIDE: Set<CourtDirection> = setOf(FRONT_RIGHT, MIDDLE_RIGHT, BACK_RIGHT)

        /** Front net zones only. */
        val FRONT_ONLY: Set<CourtDirection> = setOf(FRONT_LEFT, FRONT_RIGHT)

        /** Mid-court flat drive / defense zones only. */
        val MIDDLE_ONLY: Set<CourtDirection> = setOf(MIDDLE_LEFT, MIDDLE_RIGHT)

        /** Back court overhead zones only. */
        val BACK_ONLY: Set<CourtDirection> = setOf(BACK_LEFT, BACK_RIGHT)

        /** The traditional 4 corners (excluding middle sides). */
        val FOUR_CORNERS: Set<CourtDirection> = setOf(FRONT_LEFT, FRONT_RIGHT, BACK_LEFT, BACK_RIGHT)

        /** "FRONT_LEFT,BACK_RIGHT", the form stored in the database and in backups. */
        fun encode(corners: Iterable<CourtDirection>): String = corners.joinToString(",") { it.name }

        /** Reads [encode]'s form. Names this version doesn't know (from older or damaged data) are skipped. */
        fun decode(csv: String): List<CourtDirection> =
            csv.split(',').mapNotNull { name -> entries.firstOrNull { it.name == name.trim() } }
    }
}

/**
 * Modes for limiting or terminating a drill session.
 */
enum class DrillGoalMode(val displayName: String) {
    REPS("Rep Limit"),
    TIME("Time Limit"),
    CONTINUOUS("Endless")
}
