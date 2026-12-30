package com.example.badmintonbuddy

import com.example.badmintonbuddy.CourtDirection.BACK_LEFT
import com.example.badmintonbuddy.CourtDirection.BACK_RIGHT
import com.example.badmintonbuddy.CourtDirection.FRONT_LEFT
import com.example.badmintonbuddy.CourtDirection.FRONT_RIGHT
import com.example.badmintonbuddy.CourtDirection.MIDDLE_LEFT
import com.example.badmintonbuddy.CourtDirection.MIDDLE_RIGHT
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ShotTypeTest {
    @Test
    fun eachCornerHasItsSensibleShots() {
        val back = setOf(ShotType.CLEAR, ShotType.DROP, ShotType.SMASH)
        val front = setOf(ShotType.NET_SHOT, ShotType.LIFT, ShotType.PUSH, ShotType.KILL)
        val mid = setOf(ShotType.DRIVE, ShotType.BLOCK)
        listOf(BACK_LEFT, BACK_RIGHT).forEach { assertEquals(back, ShotType.forCorner(it).toSet()) }
        listOf(FRONT_LEFT, FRONT_RIGHT).forEach { assertEquals(front, ShotType.forCorner(it).toSet()) }
        listOf(MIDDLE_LEFT, MIDDLE_RIGHT).forEach { assertEquals(mid, ShotType.forCorner(it).toSet()) }
    }

    @Test
    fun forehandIsTheRacketSide() {
        val right = CornerNaming(CornerLabels.FOREHAND_BACKHAND, Handedness.RIGHT)
        val left = CornerNaming(CornerLabels.FOREHAND_BACKHAND, Handedness.LEFT)
        assertEquals("Front-Forehand", right.name(FRONT_RIGHT))
        assertEquals("Back-Backhand", right.name(BACK_LEFT))
        assertEquals("Front-Backhand", left.name(FRONT_RIGHT))
        assertEquals("Back-Forehand", left.name(BACK_LEFT))
        assertEquals("B-FH", left.shortName(BACK_LEFT))
        assertEquals("Back-Backhand smash", right.step(BACK_LEFT, ShotType.SMASH))
        // Left/right labels don't depend on the playing hand.
        Handedness.entries.forEach { hand ->
            val plain = CornerNaming(CornerLabels.LEFT_RIGHT, hand)
            CourtDirection.entries.forEach {
                assertEquals(it.displayName, plain.name(it))
                assertEquals(it.shortLabel, plain.shortName(it))
            }
        }
    }

    @Test
    fun theVoiceUsesTheNamesOnScreen() {
        for (labels in CornerLabels.entries) for (hand in Handedness.entries) {
            val naming = CornerNaming(labels, hand)
            CourtDirection.entries.forEach { corner ->
                assertEquals(naming.name(corner).lowercase().replace('-', ' '), CuePhrases.spokenName(corner, naming).lowercase())
            }
        }
    }

    @Test
    fun spokenCallsAddTheShotAndFallBackToThePlainCorner() {
        fun calls(settings: DrillCueSettings, shot: ShotType? = ShotType.SMASH) = CuePhrases.calls(BACK_LEFT, shot, settings).map { it.text }
        val names = DrillCueSettings(cueStyle = CueStyle.CORNER_NAMES)
        assertEquals(listOf("Back left, smash", "Back left"), calls(names))
        assertEquals(listOf("Back left"), calls(names, shot = null))
        val sides = names.copy(cornerLabels = CornerLabels.FOREHAND_BACKHAND)
        assertEquals(listOf("Back backhand, smash", "Back backhand", "Back left"), calls(sides))
        assertEquals("Back forehand, smash", calls(sides.copy(handedness = Handedness.LEFT)).first())
        assertEquals(listOf("Five, smash", "Five"), calls(sides.copy(cueStyle = CueStyle.NUMBERS)))
        assertTrue(calls(DrillCueSettings()).isEmpty(), "beeps only")
    }

    @Test
    fun onlyTheClipsInUseAreRendered() {
        assertEquals(setOf(CuePack.CORE), CuePhrases.packsFor(DrillCueSettings()))
        assertEquals(setOf(CuePack.CORE), CuePhrases.packsFor(DrillCueSettings(cueStyle = CueStyle.CORNER_NAMES)))
        assertEquals(28, CuePack.CORE.phrases.size, "every new voice renders these before its first drill, so keep them few")
        val all = CuePack.entries.flatMap { it.phrases }
        assertEquals(all.size, all.map { it.id }.toSet().size)
        assertTrue(all.all { Regex("[a-z0-9_]+").matches(it.id) })
        // Every call a setting can make is in the packs that setting loads.
        for (style in CueStyle.entries) for (labels in CornerLabels.entries) for (hand in Handedness.entries) for (shots in listOf(true, false)) {
            val settings = DrillCueSettings(cueStyle = style, callShots = shots, handedness = hand, cornerLabels = labels)
            val loaded = CuePhrases.packsFor(settings).flatMap { it.phrases }.toSet()
            CourtDirection.entries.forEach { corner ->
                val options: List<ShotType?> = if (shots) ShotType.forCorner(corner) else listOf(null)
                options.forEach { shot -> assertTrue(loaded.containsAll(CuePhrases.calls(corner, shot, settings)), "$settings $corner $shot") }
            }
        }
    }
}
