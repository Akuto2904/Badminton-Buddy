package com.example.badmintonbuddy

import com.example.badmintonbuddy.CourtDirection.BACK_LEFT
import com.example.badmintonbuddy.CourtDirection.BACK_RIGHT
import com.example.badmintonbuddy.CourtDirection.FRONT_LEFT
import com.example.badmintonbuddy.CourtDirection.FRONT_RIGHT
import com.example.badmintonbuddy.CourtDirection.MIDDLE_LEFT
import com.example.badmintonbuddy.CourtDirection.MIDDLE_RIGHT

/**
 * The patterns that ship with the app. They live in code rather than the database, so an app update can
 * correct one, and they never take space in a backup. Keep the ids stable.
 */
object BuiltInPatterns {
    private fun pattern(id: String, name: String, description: String, vararg steps: Pair<CourtDirection, ShotType>) =
        DrillPattern("builtin-$id", name, description, steps.map { (corner, shot) -> PatternStep(corner, shot) }, builtIn = true)

    val ALL: List<DrillPattern> = listOf(
        pattern(
            "front-back-straight", "Front–back straight", "Up and down one side of the court, then the other.",
            FRONT_RIGHT to ShotType.NET_SHOT, BACK_RIGHT to ShotType.CLEAR,
            FRONT_RIGHT to ShotType.NET_SHOT, BACK_RIGHT to ShotType.CLEAR,
            FRONT_LEFT to ShotType.NET_SHOT, BACK_LEFT to ShotType.CLEAR,
            FRONT_LEFT to ShotType.NET_SHOT, BACK_LEFT to ShotType.CLEAR
        ),
        pattern(
            "front-back-diagonal", "Front–back diagonal", "The longest moves on court, corner to opposite corner.",
            FRONT_RIGHT to ShotType.NET_SHOT, BACK_LEFT to ShotType.CLEAR,
            FRONT_RIGHT to ShotType.NET_SHOT, BACK_LEFT to ShotType.CLEAR,
            FRONT_LEFT to ShotType.NET_SHOT, BACK_RIGHT to ShotType.CLEAR,
            FRONT_LEFT to ShotType.NET_SHOT, BACK_RIGHT to ShotType.CLEAR
        ),
        pattern(
            "side-to-side-defence", "Side-to-side defence", "Side lunges for smash defence.",
            MIDDLE_LEFT to ShotType.BLOCK, MIDDLE_RIGHT to ShotType.BLOCK,
            MIDDLE_LEFT to ShotType.DRIVE, MIDDLE_RIGHT to ShotType.DRIVE
        ),
        pattern(
            "four-corners-clockwise", "Four corners clockwise", "Round the court from the front left.",
            FRONT_LEFT to ShotType.NET_SHOT, FRONT_RIGHT to ShotType.NET_SHOT,
            BACK_RIGHT to ShotType.CLEAR, BACK_LEFT to ShotType.CLEAR
        ),
        pattern(
            "four-corners-anticlockwise", "Four corners anticlockwise", "Round the court from the front right.",
            FRONT_RIGHT to ShotType.LIFT, FRONT_LEFT to ShotType.LIFT,
            BACK_LEFT to ShotType.DROP, BACK_RIGHT to ShotType.DROP
        ),
        pattern(
            "diagonal-x", "Diagonal X", "Both diagonals, crossing in the middle.",
            BACK_RIGHT to ShotType.DROP, FRONT_LEFT to ShotType.LIFT,
            BACK_LEFT to ShotType.DROP, FRONT_RIGHT to ShotType.LIFT
        ),
        pattern(
            "smash-rush-net", "Smash and rush the net", "Smash, then follow it in to finish at the net.",
            BACK_RIGHT to ShotType.SMASH, FRONT_RIGHT to ShotType.KILL,
            BACK_LEFT to ShotType.SMASH, FRONT_LEFT to ShotType.KILL
        ),
        pattern(
            "clear-drop-net", "Clear, drop, net", "A classic singles build-up, on both sides.",
            BACK_RIGHT to ShotType.CLEAR, BACK_LEFT to ShotType.DROP, FRONT_RIGHT to ShotType.NET_SHOT,
            BACK_LEFT to ShotType.CLEAR, BACK_RIGHT to ShotType.DROP, FRONT_LEFT to ShotType.NET_SHOT
        )
    )
}
