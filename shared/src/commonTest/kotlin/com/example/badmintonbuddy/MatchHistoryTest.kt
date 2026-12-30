package com.example.badmintonbuddy

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MatchHistoryTest {
    private fun win(score: MatchScore, side: Side, times: Int = score.config.targetPoints): MatchScore =
        (1..times).fold(score) { s, _ -> ScoreRules.addPoint(s, side) }

    private fun saved(
        id: Long,
        a: String,
        b: String,
        sets: List<FinishedSet>,
        completed: Boolean = true,
        type: MatchType = MatchType.SINGLES,
        a2: String = "",
        b2: String = "",
        updated: Long = id
    ) = SavedMatch(
        id = id,
        createdAtMillis = id,
        updatedAtMillis = updated,
        config = ScoreConfig(matchType = type),
        names = PlayerNames(listOf(a, a2, b, b2)),
        sets = sets,
        completed = completed
    )

    // --- Custom targets ---

    @Test
    fun customTargetIsClampedAndParsedSafely() {
        assertEquals(1, ScoreConfig.clampTarget(0))
        assertEquals(99, ScoreConfig.clampTarget(250))
        assertEquals(7, ScoreConfig.parseTarget("7"))
        assertEquals(99, ScoreConfig.parseTarget("123"))
        assertEquals(1, ScoreConfig.parseTarget("-5"))
        assertEquals(15, ScoreConfig.parseTarget("", fallback = 15))
        assertEquals(15, ScoreConfig.parseTarget("abc", fallback = 15))
    }

    @Test
    fun customTargetKeepsDeuceAndCapBehaviour() {
        val config = ScoreConfig(targetPoints = 7, bestOf = 1)
        assertEquals(16, config.pointCap)
        var score = MatchScore(config = config)
        repeat(6) { score = ScoreRules.addPoint(ScoreRules.addPoint(score, Side.A), Side.B) } // 6-6
        score = ScoreRules.addPoint(score, Side.A) // 7-6: needs 2-point lead
        assertFalse(score.finished)
        score = ScoreRules.addPoint(score, Side.A) // 8-6
        assertTrue(score.finished)
        assertEquals(FinishedSet(8, 6), score.finishedSets.single())

        val firstTo = win(MatchScore(config = ScoreConfig(targetPoints = 3, bestOf = 1, winByTwo = false)), Side.B)
        assertEquals(Side.B, firstTo.winner)
    }

    // --- Continue / add set ---

    @Test
    fun continuingCompletedMatchPlaysOneMoreSetOnSameRecord() {
        var score = MatchScore(config = ScoreConfig(targetPoints = 5, bestOf = 3))
        score = win(win(score, Side.A), Side.A) // A wins 2-0
        assertTrue(score.finished)
        score = ScoreRules.continueMatch(score)
        assertFalse(score.finished)
        assertNull(score.winner)
        assertEquals(3, score.setLimit)
        assertEquals(Side.A, score.server, "last game's winner serves first")
        score = win(score, Side.B) // extra set to B
        assertTrue(score.finished)
        assertEquals(3, score.finishedSets.size)
        assertEquals(2, score.setsA)
        assertEquals(1, score.setsB)
        assertEquals(Side.A, score.winner, "overall leader wins the series")
    }

    @Test
    fun continuedSeriesCanEndLevelThenBeContinuedAgain() {
        var score = win(MatchScore(config = ScoreConfig(targetPoints = 3, bestOf = 1)), Side.A) // 1-0
        score = win(ScoreRules.continueMatch(score), Side.B) // 1-1
        assertTrue(score.finished)
        assertNull(score.winner, "level series has no winner")
        assertEquals(score, ScoreRules.addPoint(score, Side.A), "finished series is locked")
        score = win(ScoreRules.continueMatch(score), Side.B) // 1-2
        assertEquals(Side.B, score.winner)
        assertEquals(3, score.finishedSets.size)
    }

    @Test
    fun continuingAnUnfinishedMatchChangesNothing() {
        val score = ScoreRules.addPoint(MatchScore(), Side.A)
        assertEquals(score, ScoreRules.continueMatch(score))
    }

    @Test
    fun savedMatchRestoresScoreboardIncludingInterruptedSeries() {
        val completed = saved(1, "Lin", "Chen", listOf(FinishedSet(21, 10), FinishedSet(21, 15)))
        val restored = completed.toMatchScore()
        assertTrue(restored.finished)
        assertEquals(Side.A, restored.winner)

        // Status in progress but 2 games already won (an "Add game" interrupted halfway): resume as one more game.
        val interrupted = completed.copy(completed = false).toMatchScore()
        assertFalse(interrupted.finished)
        assertEquals(3, interrupted.setLimit)

        val normal = saved(2, "Lin", "Chen", listOf(FinishedSet(21, 10)), completed = false).toMatchScore()
        assertNull(normal.setLimit, "genuine best-of-3 in progress keeps best-of rules")
    }

    @Test
    fun setScoresEncodeAndDecodeTolerantly() {
        val sets = listOf(FinishedSet(21, 17), FinishedSet(19, 21), FinishedSet(30, 29))
        assertEquals(sets, SavedMatch.decodeSets(SavedMatch.encodeSets(sets)))
        assertEquals(emptyList(), SavedMatch.decodeSets(""))
        assertEquals(listOf(FinishedSet(21, 5)), SavedMatch.decodeSets("x-1;21-5;10-10;7"))
    }

    // --- Head-to-head ---

    @Test
    fun headToHeadGroupsOpponentsRegardlessOfSideAndCase() {
        val matches = listOf(
            saved(1, "Lin", "Chen", listOf(FinishedSet(21, 10), FinishedSet(21, 12))), // Lin wins
            saved(2, "chen ", "LIN", listOf(FinishedSet(21, 19), FinishedSet(15, 21), FinishedSet(21, 18))), // Chen wins
            saved(3, "Lin", "Chen", listOf(FinishedSet(21, 8)), completed = false), // in progress
            saved(4, "Lin", "Chen", listOf(FinishedSet(21, 9), FinishedSet(9, 21))), // level series
            saved(5, "Lin", "Ana", listOf(FinishedSet(21, 3), FinishedSet(21, 4)), updated = 100),
            saved(6, "Lin", "Chen", emptyList()) // no sets: ignored
        )
        val records = HeadToHead.summarize(matches)
        assertEquals(2, records.size)
        assertEquals("Lin", records.first().nameY, "most recently played pairing first (Ana vs Lin)")

        val linChen = records.first { "Chen" in listOf(it.nameX, it.nameY) }
        val linIsX = linChen.nameX == "Lin"
        assertEquals(1, if (linIsX) linChen.matchesWonX else linChen.matchesWonY, "Lin match wins")
        assertEquals(1, if (linIsX) linChen.matchesWonY else linChen.matchesWonX, "Chen match wins")
        assertEquals(1, linChen.levelMatches)
        assertEquals(1, linChen.inProgress)
        assertEquals(4, linChen.matchesPlayed)
        val linSets = if (linIsX) linChen.setsWonX else linChen.setsWonY
        val chenSets = if (linIsX) linChen.setsWonY else linChen.setsWonX
        assertEquals(5, linSets) // 2 + 1 + 1 + 1
        assertEquals(3, chenSets) // 0 + 2 + 0 + 1
        assertEquals(listOf(4L, 3L, 2L, 1L), linChen.matchIds)
    }

    @Test
    fun headToHeadDoublesIgnoresPartnerOrder() {
        val matches = listOf(
            saved(1, "Ann", "Cat", listOf(FinishedSet(21, 5)), type = MatchType.DOUBLES, a2 = "Bea", b2 = "Dee"),
            saved(2, "Dee", "Bea", listOf(FinishedSet(21, 5)), type = MatchType.DOUBLES, a2 = "Cat", b2 = "Ann")
        )
        val record = HeadToHead.summarize(matches).single()
        assertEquals(2, record.matchesPlayed)
        assertEquals(1, record.matchesWonX)
        assertEquals(1, record.matchesWonY)
    }

    @Test
    fun backFromMatchDetailReturnsToHistory() {
        assertEquals(MATCH_HISTORY_DESTINATION, backDestinationFor(matchDestination(9)))
    }
}
