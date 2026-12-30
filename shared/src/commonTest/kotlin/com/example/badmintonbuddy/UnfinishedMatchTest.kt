package com.example.badmintonbuddy

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame

class UnfinishedMatchTest {
    private val names = PlayerNames().withName(0, "Dana").withName(2, "Lin")
    private val now = 1_800_000_000_000L
    private val day = 24 * 60 * 60 * 1_000L

    private fun saved(id: Long, updated: Long, completed: Boolean = false) =
        SavedMatch(id, updated, updated, ScoreConfig(), names, listOf(FinishedSet(15, 9)), completed)

    private fun find(vararg matches: SavedMatch, score: MatchScore = MatchScore()) = UnfinishedMatch.of(score, names, matches.toList(), now)

    @Test
    fun nothingToContinueWithoutAMatch() {
        assertNull(find())
        assertNull(find(saved(1, now, completed = true)))
        assertNull(find(score = MatchScore(finishedSets = listOf(FinishedSet(15, 9), FinishedSet(15, 9)), finished = true)))
    }

    @Test
    fun theScoreboardComesFirst() {
        val match = find(saved(1, now), score = MatchScore(pointsA = 8, pointsB = 5, finishedSets = listOf(FinishedSet(15, 9))))
        assertNull(match?.saved)
        assertEquals("Games 1–0 • 8–5 in this game", match?.score)
        assertEquals("3–0 in this game", find(score = MatchScore(pointsA = 3))?.score)
    }

    @Test
    fun theLastSavedMatchIsOfferedForAWeek() {
        val last = saved(2, now - 7 * day)
        val match = find(saved(1, now - 8 * day, completed = true), last)
        assertSame(last, match?.saved)
        assertEquals("Games 1–0", match?.score)
        assertNull(find(saved(2, now - 7 * day - 1)))
    }

    @Test
    fun anOlderMatchLeftUnfinishedIsNotOffered() {
        assertNull(find(saved(1, now - 2 * day), saved(2, now - day, completed = true)))
    }
}
