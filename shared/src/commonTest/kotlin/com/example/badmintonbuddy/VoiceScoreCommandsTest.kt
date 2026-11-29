package com.example.badmintonbuddy

import com.example.badmintonbuddy.VoiceCommand.AddPoint
import com.example.badmintonbuddy.VoiceCommand.ReadScore
import com.example.badmintonbuddy.VoiceCommand.RemovePoint
import com.example.badmintonbuddy.VoiceCommand.StopListening
import com.example.badmintonbuddy.VoiceCommand.SwitchServer
import com.example.badmintonbuddy.VoiceCommand.Undo
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class VoiceScoreCommandsTest {
    private val noNames = PlayerNames()
    private val singles = PlayerNames().withName(0, "Dillon").withName(2, "Priya")
    private val doubles = PlayerNames(listOf("Dillon", "Sam", "Priya", "Marcus"))

    private fun singles(text: String, names: PlayerNames = singles) =
        parseScoreCommand(listOf(text), names, MatchType.SINGLES)

    private fun doubles(text: String, names: PlayerNames = doubles) =
        parseScoreCommand(listOf(text), names, MatchType.DOUBLES)

    private fun assertAll(expected: VoiceCommand?, phrases: List<String>, parse: (String) -> VoiceCommand?) =
        phrases.forEach { assertEquals(expected, parse(it), "\"$it\"") }

    // ---------- add ----------

    private val addToA = listOf(
        "point to A", "point A", "A point", "Point to player A.", "point to side A", "point for team A",
        "A scores", "a point to a", "plus one A", "add a point to A", "um, point to A please", "OKAY point A"
    )
    private val addToB = listOf(
        "point to B", "point B", "B point", "point to side B", "point for team b", "B scores", "B wins the rally",
        "a point to B", "give a point to B", "point to bee", "point to be", "point B!", "add point B"
    )

    @Test
    fun addPointByLetterInSinglesAndDoubles() {
        assertAll(AddPoint(Side.A), addToA) { singles(it) }
        assertAll(AddPoint(Side.B), addToB) { singles(it) }
        assertAll(AddPoint(Side.A), addToA) { doubles(it) }
        assertAll(AddPoint(Side.B), addToB) { doubles(it) }
    }

    @Test
    fun addPointByCustomName() {
        assertAll(
            AddPoint(Side.A),
            listOf("point Dillon", "point to Dillon", "Dillon scores", "Dillon scored", "Dillon score",
                "Dillon wins the rally", "Dillon wins", "Dillon won the point", "DILLON POINT", "point for dillon please")
        ) { singles(it) }
        assertAll(AddPoint(Side.B), listOf("point Priya", "Priya scores", "Priya wins the rally", "point to Priya")) { singles(it) }
    }

    @Test
    fun doublesEitherPartnerNamesTheTeam() {
        assertAll(AddPoint(Side.A), listOf("point Dillon", "Sam scores", "point to Dillon and Sam", "Sam wins the rally", "point team A")) { doubles(it) }
        assertAll(AddPoint(Side.B), listOf("point Priya", "Marcus scores", "point to Priya and Marcus", "Marcus wins the rally")) { doubles(it) }
    }

    @Test
    fun defaultLabelsWorkWhileNamesAreBlank() {
        assertEquals(AddPoint(Side.A), singles("point to player one", noNames))
        assertEquals(AddPoint(Side.A), singles("point player 1", noNames))
        assertEquals(AddPoint(Side.B), singles("player two scores", noNames))
        assertEquals(AddPoint(Side.A), doubles("point P1", noNames))
        assertEquals(AddPoint(Side.A), doubles("point to p 2", noNames))
        assertEquals(AddPoint(Side.B), doubles("P3 scores", noNames))
        assertEquals(AddPoint(Side.B), doubles("point P4", noNames))
        // Once a custom name replaces the label, the label no longer names anyone.
        assertNull(singles("point to player one", singles))
    }

    @Test
    fun multiWordNamesMatchInFullOrByFirstName() {
        val names = PlayerNames().withName(0, "Mary Jane").withName(2, "Tom")
        assertEquals(AddPoint(Side.A), singles("point to Mary Jane", names))
        assertEquals(AddPoint(Side.A), singles("Mary scores", names))
        assertEquals(AddPoint(Side.B), singles("Tom scores", names))
    }

    @Test
    fun namesThatLookLikeFillersStillWork() {
        val names = PlayerNames().withName(0, "Will").withName(2, "Joy")
        assertEquals(AddPoint(Side.A), singles("Will scores", names))
        assertEquals(AddPoint(Side.B), singles("point Joy", names))
    }

    // ---------- remove ----------

    private val removeFromB = listOf(
        "remove point from B", "remove a point from B", "revoke point from B", "take a point off B",
        "take a point away from B", "take one off B", "minus one B", "B minus one", "minus 1 B", "deduct a point from B",
        "point off B", "please remove point from be"
    )

    @Test
    fun removePointPhrases() {
        assertAll(RemovePoint(Side.B), removeFromB) { singles(it) }
        assertAll(RemovePoint(Side.B), removeFromB) { doubles(it) }
        assertAll(RemovePoint(Side.A), listOf("remove point from A", "take a point off A", "A minus one", "minus one A", "revoke point from team A")) { singles(it) }
        assertAll(RemovePoint(Side.A), listOf("remove point from Dillon", "take a point off Dillon", "Dillon minus one")) { singles(it) }
        assertAll(RemovePoint(Side.B), listOf("remove point from Marcus", "Priya minus one")) { doubles(it) }
    }

    // ---------- other commands ----------

    @Test
    fun otherCommands() {
        listOf<(String) -> VoiceCommand?>({ singles(it) }, { doubles(it) }).forEach { parse ->
            assertAll(Undo, listOf("undo", "Undo!", "undo that", "undo the last point", "um undo please")) { parse(it) }
            assertAll(SwitchServer, listOf("switch server", "change server", "switch the serve", "swap service", "other server")) { parse(it) }
            assertAll(ReadScore, listOf("what's the score", "whats the score?", "score", "Score please", "what is the score", "read the score", "tell me the score")) { parse(it) }
            assertAll(StopListening, listOf("stop listening", "stop", "Stop listening please.", "stop voice scoring", "voice off")) { parse(it) }
        }
    }

    // ---------- mis-hearings ----------

    @Test
    fun nearMissNamesWithinTheEditDistance() {
        assertEquals(AddPoint(Side.A), singles("point to Dilon")) // 1 edit, 6 letters
        assertEquals(AddPoint(Side.A), singles("point to Dillan"))
        assertEquals(AddPoint(Side.A), singles("point to Dillion"))
        assertEquals(AddPoint(Side.B), singles("point to Pria")) // 1 edit, 5 letters
        assertNull(singles("point to Prr"), "2 edits for a 5-letter name is too far")
        assertNull(singles("point to Dilbert"), "3 edits")
        val shortNames = PlayerNames().withName(0, "Jo").withName(2, "Ed")
        assertEquals(AddPoint(Side.A), singles("Jo scores", shortNames))
        assertNull(singles("Joe scores", shortNames), "two-letter names must be heard exactly")
    }

    @Test
    fun editDistanceRules() {
        assertEquals(0, VoiceScoreParser.allowedDistance(2))
        assertEquals(1, VoiceScoreParser.allowedDistance(3))
        assertEquals(1, VoiceScoreParser.allowedDistance(5))
        assertEquals(2, VoiceScoreParser.allowedDistance(6))
        assertEquals(1, VoiceScoreParser.editDistance("dilon", "dillon"))
        assertEquals(3, VoiceScoreParser.editDistance("kitten", "sitting"))
        assertEquals(0, VoiceScoreParser.editDistance("", ""))
    }

    @Test
    fun commandWordsAreNeverMistakenForNames() {
        // "Pint" is one edit from "point", but command words are never fuzzy-matched.
        val names = PlayerNames().withName(0, "Pint").withName(2, "Priya")
        assertEquals(AddPoint(Side.B), singles("point to Priya", names))
        assertEquals(AddPoint(Side.A), singles("point to Pint", names))
    }

    // ---------- ambiguity: never guess ----------

    @Test
    fun ambiguousOrEmptyInputReturnsNull() {
        val ambiguous = listOf(
            "", "   ", "um", "please", "point", "Joe scores", "remove point", "minus one", "Dillon", "A", "hello there",
            "point to A and B", "Dillon and Priya score", "remove point from A or B", "point to Dillon B",
            "undo point A", "switch server to B", "point to left", "point to right", "nice rally"
        )
        assertAll(null, ambiguous) { singles(it) }
        assertNull(parseScoreCommand(emptyList(), singles, MatchType.SINGLES))
    }

    @Test
    fun aNameOnBothTeamsIsAmbiguous() {
        val shared = PlayerNames(listOf("Sam", "Dillon", "Sam", "Marcus"))
        assertNull(doubles("point Sam", shared))
        assertEquals(AddPoint(Side.A), doubles("point Dillon", shared))
        assertNull(singles("point Sam", PlayerNames().withName(0, "Sam").withName(2, "sam")))
    }

    @Test
    fun aNearMissThatFitsBothSidesIsAmbiguous() {
        val names = PlayerNames().withName(0, "Sara").withName(2, "Sarah")
        assertEquals(AddPoint(Side.A), singles("point Sara", names), "exact hit wins over a near miss")
        assertEquals(AddPoint(Side.B), singles("point Sarah", names))
        assertNull(singles("point Saran", names), "one edit from both names")
    }

    @Test
    fun usesTheFirstAlternativeThatParses() {
        assertEquals(
            AddPoint(Side.B),
            parseScoreCommand(listOf("pointy pre are", "point to Priya", "point to Dillon"), singles, MatchType.SINGLES)
        )
        assertEquals(
            RemovePoint(Side.A),
            parseScoreCommand(listOf("", "point to A and B", "minus one A"), singles, MatchType.SINGLES)
        )
        assertNull(parseScoreCommand(listOf("hello", "nice shot"), singles, MatchType.SINGLES))
    }

    @Test
    fun singlesIgnoresTheSecondPartnerNames() {
        // Names typed while in doubles stay in slots 1 and 3, but aren't players in singles.
        assertNull(singles("Sam scores", doubles))
        assertEquals(AddPoint(Side.A), doubles("Sam scores", doubles))
    }
}
