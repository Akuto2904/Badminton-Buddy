package com.example.badmintonbuddy

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ScorekeepingTest {
    private fun play(score: MatchScore, vararg sides: Side): MatchScore =
        sides.fold(score) { s, side -> ScoreRules.addPoint(s, side) }

    private fun repeat(score: MatchScore, side: Side, times: Int): MatchScore =
        (1..times).fold(score) { s, _ -> ScoreRules.addPoint(s, side) }

    @Test
    fun incrementAndDecrementPointsWithinCurrentSet() {
        var score = play(MatchScore(), Side.A, Side.A, Side.B)
        assertEquals(2, score.pointsA)
        assertEquals(1, score.pointsB)
        assertEquals(Side.B, score.server)
        score = ScoreRules.removePoint(score, Side.B)
        assertEquals(0, score.pointsB)
        score = ScoreRules.removePoint(score, Side.B)
        assertEquals(0, score.pointsB, "never below zero")
    }

    @Test
    fun reachingTargetWithTwoPointLeadWinsTheSet() {
        val score = repeat(MatchScore(), Side.A, 21)
        assertEquals(1, score.setsA)
        assertEquals(0, score.pointsA)
        assertEquals(FinishedSet(21, 0), score.finishedSets.single())
        assertNull(score.winner)
    }

    @Test
    fun deuceNeedsTwoPointLeadAndCapsAtThirty() {
        var score = MatchScore()
        repeat(20) { score = play(score, Side.A, Side.B) } // 20-20
        score = play(score, Side.A) // 21-20: not yet
        assertEquals(0, score.setsA)
        score = play(score, Side.A) // 22-20
        assertEquals(1, score.setsA)

        var capped = MatchScore()
        repeat(29) { capped = play(capped, Side.A, Side.B) } // 29-29
        capped = play(capped, Side.B) // 29-30: golden point
        assertEquals(FinishedSet(29, 30), capped.finishedSets.single())
    }

    @Test
    fun firstToTargetWhenWinByTwoIsOff() {
        val config = ScoreConfig(targetPoints = 11, winByTwo = false)
        var score = MatchScore(config = config)
        repeat(10) { score = play(score, Side.A, Side.B) } // 10-10
        score = play(score, Side.B)
        assertEquals(FinishedSet(10, 11), score.finishedSets.single())
    }

    @Test
    fun bestOfThreeEndsAfterTwoSetWinsAndLocksScore() {
        var score = MatchScore(config = ScoreConfig(bestOf = 3, targetPoints = 11))
        score = repeat(score, Side.B, 11)
        assertNull(score.winner)
        score = repeat(score, Side.B, 11)
        assertEquals(Side.B, score.winner)
        assertEquals(2, score.setsB)
        assertEquals(score, ScoreRules.addPoint(score, Side.A), "no points after match ends")
    }

    @Test
    fun bestOfOneEndsAfterOneSet() {
        val score = repeat(MatchScore(config = ScoreConfig(bestOf = 1, targetPoints = 15)), Side.A, 15)
        assertEquals(Side.A, score.winner)
    }

    @Test
    fun serveSideFollowsServerScoreParity() {
        var score = play(MatchScore(), Side.A)
        assertEquals(Side.A, score.server)
        assertTrue(!score.serveFromRight, "odd score serves from the left")
        score = play(score, Side.A)
        assertTrue(score.serveFromRight)
    }

    @Test
    fun resetSetClearsOnlyCurrentPoints() {
        var score = repeat(MatchScore(config = ScoreConfig(targetPoints = 11)), Side.A, 11)
        score = play(score, Side.B, Side.B)
        score = ScoreRules.resetSet(score)
        assertEquals(0, score.pointsB)
        assertEquals(1, score.setsA)
    }

    private val doubles = ScoreConfig(matchType = MatchType.DOUBLES)

    @Test
    fun singlesServiceCourtFollowsServerScore() {
        var score = MatchScore()
        assertEquals(ServiceState(Side.A, CourtBox.RIGHT, 0, 0), score.service) // 0: even → right
        score = play(score, Side.A)
        assertEquals(CourtBox.LEFT, score.service.box) // 1: odd → left
        score = play(score, Side.B) // B wins serve on 1: odd → left
        assertEquals(Side.B, score.service.servingSide)
        assertEquals(CourtBox.LEFT, score.service.box)
        score = play(score, Side.B) // 2: even → right
        assertEquals(CourtBox.RIGHT, score.service.box)
    }

    @Test
    fun doublesServingSideWinSwapsServerToOtherCourt() {
        var score = MatchScore(config = doubles)
        // 0-0: P1 (A, right) serves to P3 (B, right, diagonally opposite).
        assertEquals(ServiceState(Side.A, CourtBox.RIGHT, serverIndex = 0, receiverIndex = 0), score.service)
        score = play(score, Side.A) // serving side wins: A swaps, P1 keeps serving from the left
        assertEquals(1, score.rightPlayerA)
        assertEquals(0, score.rightPlayerB, "receiving side never swaps")
        assertEquals(ServiceState(Side.A, CourtBox.LEFT, serverIndex = 0, receiverIndex = 1), score.service)
        score = play(score, Side.A) // 2-0: P1 swaps back to the right
        assertEquals(ServiceState(Side.A, CourtBox.RIGHT, serverIndex = 0, receiverIndex = 0), score.service)
    }

    @Test
    fun doublesServiceOverKeepsPositionsAndUsesScoreParity() {
        var score = play(MatchScore(config = doubles), Side.A) // 1-0, A swapped: P2 right, P1 left
        score = play(score, Side.B) // receiving side wins: nobody moves, B serves on 1 (odd → left)
        assertEquals(1, score.rightPlayerA)
        assertEquals(0, score.rightPlayerB)
        // B's left court holds P4 (index 1); A's left court holds P1 (index 0).
        assertEquals(ServiceState(Side.B, CourtBox.LEFT, serverIndex = 1, receiverIndex = 0), score.service)
        score = play(score, Side.A) // service over again: A on 2 (even → right) → P2 serves to P3
        assertEquals(ServiceState(Side.A, CourtBox.RIGHT, serverIndex = 1, receiverIndex = 0), score.service)
    }

    @Test
    fun newGameResetsDoublesLineUpAndManualOverridesWork() {
        var score = play(MatchScore(config = doubles.copy(targetPoints = 11)), Side.B) // B serves, no swap
        score = play(score, Side.B) // B swaps
        assertEquals(1, score.rightPlayerB)
        score = repeat(score, Side.B, 9) // B wins set 11-0
        assertEquals(0, score.rightPlayerB, "line-up resets for the new game")
        assertEquals(Side.B, score.server, "game winner serves first")
        score = ScoreRules.switchServer(score)
        assertEquals(Side.A, score.server)
        score = ScoreRules.swapPositions(score, Side.A)
        assertEquals(1, score.rightPlayerA)
    }

    @Test
    fun playerNameDefaultsAndCustomNames() {
        val defaults = PlayerNames()
        assertEquals("Player 1", defaults.team(Side.A, MatchType.SINGLES))
        assertEquals("Player 2", defaults.team(Side.B, MatchType.SINGLES))
        assertEquals("Team A (P1 & P2)", defaults.team(Side.A, MatchType.DOUBLES))
        assertEquals("Team B (P3 & P4)", defaults.team(Side.B, MatchType.DOUBLES))
        assertEquals("P4", defaults.player(Side.B, 1, MatchType.DOUBLES))

        val custom = defaults.withName(0, "  Lin ").withName(3, "Chen")
        assertEquals("Lin", custom.team(Side.A, MatchType.SINGLES))
        assertEquals("Team A (Lin & P2)", custom.team(Side.A, MatchType.DOUBLES))
        assertEquals("Team B (P3 & Chen)", custom.team(Side.B, MatchType.DOUBLES))
        assertEquals("Player 2", custom.team(Side.B, MatchType.SINGLES), "singles B uses index 2 only")
        assertEquals(PlayerNames.MAX_NAME_LENGTH, defaults.withName(1, "x".repeat(50)).entries[1].length)
    }

    @Test
    fun capsForEachTarget() {
        assertEquals(30, ScoreConfig(targetPoints = 21).pointCap)
        assertEquals(21, ScoreConfig(targetPoints = 15).pointCap)
        assertEquals(15, ScoreConfig(targetPoints = 11).pointCap)
        assertEquals(2, ScoreConfig(bestOf = 3).setsToWin)
        assertEquals(1, ScoreConfig(bestOf = 1).setsToWin)
    }
}
