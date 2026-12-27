package com.example.badmintonbuddy

/** A stroke that a drill can call along with a corner. [row] is the court depth it is played from. */
enum class ShotType(val label: String, val row: Int) {
    CLEAR("Clear", 2),
    DROP("Drop", 2),
    SMASH("Smash", 2),
    NET_SHOT("Net shot", 0),
    LIFT("Lift", 0),
    PUSH("Push", 0),
    KILL("Kill", 0),
    DRIVE("Drive", 1),
    BLOCK("Block", 1);

    companion object {
        /** The shots that make sense from [corner]: overheads at the rear, net shots at the front, drives and blocks between. */
        fun forCorner(corner: CourtDirection): List<ShotType> = entries.filter { it.row == corner.row }
    }
}

enum class Handedness(val label: String) {
    RIGHT("Right-handed"),
    LEFT("Left-handed");

    companion object {
        fun fromName(name: String?): Handedness = entries.firstOrNull { it.name == name } ?: RIGHT
    }
}

enum class CornerLabels(val label: String) {
    LEFT_RIGHT("Left / Right"),
    FOREHAND_BACKHAND("Forehand / Backhand");

    companion object {
        fun fromName(name: String?): CornerLabels = entries.firstOrNull { it.name == name } ?: LEFT_RIGHT
    }
}

/** How corners are named on screen and aloud. The forehand side is the racket side, so it depends on [handedness]. */
data class CornerNaming(
    val labels: CornerLabels = CornerLabels.LEFT_RIGHT,
    val handedness: Handedness = Handedness.RIGHT
) {
    fun isForehand(corner: CourtDirection): Boolean = (corner.col == 1) == (handedness == Handedness.RIGHT)

    /** "Front-Left" or "Front-Forehand". */
    fun name(corner: CourtDirection): String = when (labels) {
        CornerLabels.LEFT_RIGHT -> corner.displayName
        CornerLabels.FOREHAND_BACKHAND ->
            corner.displayName.substringBefore('-') + if (isForehand(corner)) "-Forehand" else "-Backhand"
    }

    /** "FL", or "F-FH" with forehand/backhand labels. */
    fun shortName(corner: CourtDirection): String = when (labels) {
        CornerLabels.LEFT_RIGHT -> corner.shortLabel
        CornerLabels.FOREHAND_BACKHAND -> corner.shortLabel.take(1) + if (isForehand(corner)) "-FH" else "-BH"
    }

    /** "Back-Left smash", or just the corner without a [shot]. */
    fun step(corner: CourtDirection, shot: ShotType?): String =
        if (shot == null) name(corner) else "${name(corner)} ${shot.label.lowercase()}"
}
