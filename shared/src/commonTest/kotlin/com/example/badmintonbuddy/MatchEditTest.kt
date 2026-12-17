package com.example.badmintonbuddy

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MatchEditTest {
    private val bwf15 = ScoreConfig.STANDARD_15
    private val bwf21 = ScoreConfig.CLASSIC_21

    private fun valid(a: Int, b: Int, config: ScoreConfig) = MatchEdit.gameProblem(a, b, config) == null

    @Test
    fun bwf15GameScores() {
        listOf(15 to 0, 15 to 13, 13 to 15, 16 to 14, 19 to 21, 21 to 19, 21 to 20, 20 to 21).forEach { (a, b) ->
            assertTrue(valid(a, b, bwf15), "$a–$b is a valid 3×15 game")
        }
        listOf(15 to 14, 14 to 12, 17 to 14, 18 to 15, 22 to 20, 21 to 21, 30 to 29, 21 to 18).forEach { (a, b) ->
            assertTrue(!valid(a, b, bwf15), "$a–$b is not a valid 3×15 game")
        }
        assertEquals("No game goes past 21 in this format.", MatchEdit.gameProblem(22, 20, bwf15))
        assertEquals("A game needs exactly one winner.", MatchEdit.gameProblem(14, 14, bwf15))
        assertEquals("The game isn't finished: it's played to 15.", MatchEdit.gameProblem(12, 9, bwf15))
        assertEquals("The game isn't finished: at 15–14 the winner needs a 2-point lead.", MatchEdit.gameProblem(15, 14, bwf15))
        assertEquals("The game would have ended earlier, so 17–14 can't be a final score.", MatchEdit.gameProblem(17, 14, bwf15))
    }

    @Test
    fun bwf21GameScores() {
        listOf(21 to 0, 21 to 19, 22 to 20, 28 to 30, 30 to 28, 30 to 29, 29 to 30).forEach { (a, b) ->
            assertTrue(valid(a, b, bwf21), "$a–$b is a valid 3×21 game")
        }
        listOf(21 to 20, 15 to 13, 23 to 20, 31 to 29, 21 to 21).forEach { (a, b) ->
            assertTrue(!valid(a, b, bwf21), "$a–$b is not a valid 3×21 game")
        }
    }

    @Test
    fun customGameScores() {
        val firstTo11 = ScoreConfig(bestOf = 1, targetPoints = 11, winByTwo = false)
        assertTrue(valid(11, 10, firstTo11))
        assertTrue(!valid(12, 10, firstTo11), "past the target when there's no deuce")
        assertTrue(!valid(10, 9, firstTo11))
        val elevenWinBy2 = ScoreConfig(bestOf = 3, targetPoints = 11, winByTwo = true)
        assertTrue(valid(15, 14, elevenWinBy2), "cap 15")
        assertTrue(valid(13, 11, elevenWinBy2))
        assertTrue(!valid(16, 14, elevenWinBy2))
        assertTrue(!valid(-1, 11, elevenWinBy2))
    }

    @Test
    fun validateNumbersEachProblemAndChecksTheGameCount() {
        val games = listOf(FinishedSet(15, 10), FinishedSet(15, 14), FinishedSet(22, 20))
        assertEquals(
            listOf(
                "Game 2: The game isn't finished: at 15–14 the winner needs a 2-point lead.",
                "Game 3: No game goes past 21 in this format."
            ),
            MatchEdit.validate(games, bwf15)
        )
        assertEquals(listOf("Every game needs a score."), MatchEdit.validate(games.take(2), bwf15, expectedGames = 3))
        assertEquals(emptyList(), MatchEdit.validate(listOf(FinishedSet(15, 10), FinishedSet(21, 20)), bwf15))
        assertNull(MatchEdit.parsePoints(""))
        assertNull(MatchEdit.parsePoints("x"))
        assertEquals(21, MatchEdit.parsePoints(" 21 "))
    }

    private fun saved(id: Long, sets: List<FinishedSet>, a: String = "Ana", b: String = "Ben") = SavedMatch(
        id = id, createdAtMillis = id, updatedAtMillis = id, config = bwf15,
        names = PlayerNames(listOf(a, "", b, "")), sets = sets, completed = true
    )

    @Test
    fun correctedGamesRecomputeTheWinnerAndHeadToHead() {
        val original = saved(1, listOf(FinishedSet(15, 10), FinishedSet(15, 12)))
        val other = saved(2, listOf(FinishedSet(15, 3), FinishedSet(15, 4)))
        val before = HeadToHead.summarize(listOf(original, other)).single()
        assertEquals(2 to 0, before.matchesWonX to before.matchesWonY) // Ana 2–0

        // The second game was really Ben's, and so was the decider.
        val corrected = original.copy(
            sets = listOf(FinishedSet(15, 10), FinishedSet(13, 15), FinishedSet(19, 21)),
            editedAtMillis = 99
        )
        assertEquals(Side.B, corrected.winner)
        assertTrue(corrected.edited)
        val after = HeadToHead.summarize(listOf(corrected, other)).single()
        assertEquals("Ana", after.nameX)
        assertEquals(1 to 1, after.matchesWonX to after.matchesWonY)
        assertEquals(3 to 2, after.setsWonX to after.setsWonY)

        // Correcting a name moves the match to the right pairing.
        val renamed = corrected.copy(names = PlayerNames(listOf("Ana", "", "Cat", "")))
        val records = HeadToHead.summarize(listOf(renamed, other))
        assertEquals(2, records.size)
        assertNotNull(records.firstOrNull { it.nameY == "Cat" && it.matchesWonY == 1 })
    }
}
