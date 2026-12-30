package com.example.badmintonbuddy

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ScoringFormatTest {
    private val bwf15 = ScoreConfig.STANDARD_15
    private val bwf21 = ScoreConfig.CLASSIC_21

    private fun MatchScore.add(side: Side, times: Int = 1): MatchScore =
        (1..times).fold(this) { acc, _ -> ScoreRules.addPoint(acc, side) }

    /** Alternates points up to [n]-[n] (A scores first each round). */
    private fun MatchScore.toAll(n: Int): MatchScore = (1..n).fold(this) { acc, _ -> acc.add(Side.A).add(Side.B) }

    private fun MatchScore.winGame(side: Side): MatchScore = add(side, config.targetPoints)

    // ---------- formats ----------

    @Test
    fun formatsAreDerivedFromSettings() {
        assertEquals(ScoringFormat.BWF_15, bwf15.format)
        assertEquals(ScoringFormat.BWF_21, bwf21.format)
        assertEquals(ScoringFormat.BWF_15, bwf15.copy(matchType = MatchType.DOUBLES).format)
        assertEquals(ScoringFormat.CUSTOM, bwf15.copy(bestOf = 1).format)
        assertEquals(ScoringFormat.CUSTOM, bwf21.copy(winByTwo = false).format)
        assertEquals(ScoringFormat.CUSTOM, ScoreConfig(targetPoints = 11).format)
        assertEquals(ScoringFormat.BWF_15, ScoringFormat.DEFAULT)
        assertNull(ScoringFormat.CUSTOM.preset())
        assertEquals(MatchType.DOUBLES, ScoringFormat.BWF_21.preset(MatchType.DOUBLES)!!.matchType)
    }

    @Test
    fun capsAndIntervalPoints() {
        assertEquals(21, bwf15.pointCap)
        assertEquals(30, bwf21.pointCap)
        assertEquals(8, bwf15.intervalPoint)
        assertEquals(11, bwf21.intervalPoint)
        // Custom targets use ceil(target / 2).
        assertEquals(6, ScoreConfig(targetPoints = 11).intervalPoint)
        assertEquals(4, ScoreConfig(targetPoints = 7).intervalPoint)
        assertEquals(5, ScoreConfig(targetPoints = 10).intervalPoint)
        assertEquals(1, ScoreConfig(targetPoints = 1).intervalPoint)
    }

    @Test
    fun storedSettingsRoundTripAndRejectGarbage() {
        val custom = ScoreConfig(bestOf = 1, targetPoints = 11, winByTwo = false, matchType = MatchType.DOUBLES)
        assertEquals(custom, ScoreConfigCodec.decode(ScoreConfigCodec.encode(custom)))
        assertEquals(bwf15, ScoreConfigCodec.decode(ScoreConfigCodec.encode(bwf15)))
        assertNull(ScoreConfigCodec.decode(null))
        assertNull(ScoreConfigCodec.decode("3|15|true"))
        assertNull(ScoreConfigCodec.decode("2|15|true|SINGLES"))
        assertNull(ScoreConfigCodec.decode("3|x|true|SINGLES"))
    }

    // ---------- game winners at the boundaries ----------

    @Test
    fun bwf15At14AllNeedsTwoClearPoints() {
        val deuce = MatchScore(config = bwf15).toAll(14)
        assertEquals(14 to 14, deuce.pointsA to deuce.pointsB)
        val fifteen14 = deuce.add(Side.A)
        assertEquals(0, fifteen14.finishedSets.size, "15–14 doesn't win a 3×15 game")
        val won = fifteen14.add(Side.A)
        assertEquals(listOf(FinishedSet(16, 14)), won.finishedSets)
        assertEquals(Side.A, won.server, "the game winner serves first in the next game")
        assertEquals(0, won.pointsA)
    }

    @Test
    fun bwf15At20AllTheNextPointWins() {
        val twentyAll = MatchScore(config = bwf15).toAll(20)
        assertEquals(0, twentyAll.finishedSets.size)
        val won = twentyAll.add(Side.B)
        assertEquals(listOf(FinishedSet(20, 21)), won.finishedSets, "21–20 at the cap")
        assertEquals(Side.B, won.server)
    }

    @Test
    fun bwf21At29AllTheNextPointWins() {
        val score = MatchScore(config = bwf21).toAll(29)
        assertEquals(0, score.finishedSets.size)
        assertEquals(listOf(FinishedSet(30, 29)), score.add(Side.A).finishedSets)
        // A plain 21–19 still wins.
        assertEquals(listOf(FinishedSet(21, 19)), MatchScore(config = bwf21).add(Side.B, 19).add(Side.A, 21).finishedSets)
    }

    // ---------- event timing ----------

    @Test
    fun intervalAt8In3x15OncePerGame() {
        val seven = MatchScore(config = bwf15).add(Side.A, 7).add(Side.B, 3)
        val eight = seven.add(Side.A)
        assertEquals(listOf<MatchEvent>(MatchEvent.MidGameInterval(60)), MatchEvents.after(seven, eight))
        // The trailing side reaching 8 later doesn't prompt again in this game.
        val laterA = eight.add(Side.A, 3)
        val b7 = laterA.add(Side.B, 4)
        assertEquals(emptyList(), MatchEvents.after(b7, b7.add(Side.B)))
        assertEquals(emptyList(), MatchEvents.after(eight, eight.add(Side.A)))
    }

    @Test
    fun intervalAt11In3x21() {
        val ten = MatchScore(config = bwf21).add(Side.B, 10).add(Side.A, 10)
        val tenNine = MatchScore(config = bwf21).add(Side.B, 10).add(Side.A, 9)
        assertEquals(emptyList(), MatchEvents.after(tenNine, ten), "10–10 isn't the interval")
        assertEquals(listOf<MatchEvent>(MatchEvent.MidGameInterval()), MatchEvents.after(ten, ten.add(Side.A)))
        val eightIn21 = MatchScore(config = bwf21).add(Side.A, 7)
        assertEquals(emptyList(), MatchEvents.after(eightIn21, eightIn21.add(Side.A)), "8 means nothing in 3×21")
    }

    @Test
    fun midGameChangeOfEndsOnlyInTheDecidingGame() {
        // Game 1: interval only.
        val g1 = MatchScore(config = bwf15).add(Side.A, 7)
        assertEquals(listOf<MatchEvent>(MatchEvent.MidGameInterval()), MatchEvents.after(g1, g1.add(Side.A)))
        // Game 2 at 1–0: still not deciding.
        val g2 = MatchScore(config = bwf15).winGame(Side.A).add(Side.B, 7)
        assertFalse(g2.isDecidingGame)
        assertEquals(listOf<MatchEvent>(MatchEvent.MidGameInterval()), MatchEvents.after(g2, g2.add(Side.B)))
        // Game 3 at 1–1: interval and change of ends together.
        val g3 = MatchScore(config = bwf15).winGame(Side.A).winGame(Side.B).add(Side.B, 7)
        assertTrue(g3.isDecidingGame)
        assertEquals(
            listOf(MatchEvent.MidGameInterval(), MatchEvent.ChangeEnds(midGame = true)),
            MatchEvents.after(g3, g3.add(Side.B))
        )
    }

    @Test
    fun bestOfOneGameIsTheDecidingGame() {
        val single = MatchScore(config = bwf15.copy(bestOf = 1)).add(Side.B, 7)
        assertTrue(single.isDecidingGame)
        assertEquals(
            listOf(MatchEvent.MidGameInterval(), MatchEvent.ChangeEnds(midGame = true)),
            MatchEvents.after(single, single.add(Side.B))
        )
        val won = single.add(Side.B, 8)
        assertTrue(won.finished)
        assertEquals(listOf<MatchEvent>(MatchEvent.MatchOver(Side.B)), MatchEvents.after(single.add(Side.B, 7), won))
    }

    @Test
    fun endOfGameChangesEndsAndStartsTheBreak() {
        val nearlyWon = MatchScore(config = bwf15).add(Side.A, 14)
        val won = nearlyWon.add(Side.A)
        assertEquals(
            listOf(MatchEvent.ChangeEnds(midGame = false), MatchEvent.GameBreak(120)),
            MatchEvents.after(nearlyWon, won)
        )
        // A game won with the leading score crossing the interval point never also raises an interval.
        val tiny = MatchScore(config = ScoreConfig(targetPoints = 1, winByTwo = false, bestOf = 3))
        assertEquals(listOf(MatchEvent.ChangeEnds(false), MatchEvent.GameBreak()), MatchEvents.after(tiny, tiny.add(Side.A)))
    }

    @Test
    fun courtEndsFollowTheChanges() {
        val start = MatchScore(config = bwf15)
        assertFalse(start.endsSwapped)
        val game2 = start.winGame(Side.A)
        assertTrue(game2.endsSwapped, "ends change after game 1")
        val game3 = game2.winGame(Side.B)
        assertFalse(game3.endsSwapped, "and again after game 2")
        assertFalse(game3.add(Side.A, 7).endsSwapped)
        assertTrue(game3.add(Side.A, 8).endsSwapped, "and at 8 in the deciding game")
        // Taking the 8th point back puts the ends back.
        assertFalse(ScoreRules.removePoint(game3.add(Side.A, 8), Side.A).endsSwapped)
    }

    // ---------- the scoreboard: once per moment, undo ----------

    private fun board(prompts: Boolean = true) = ScorekeepingViewModel(
        repositoryProvider = { null },
        initialConfig = bwf15,
        promptsEnabled = { prompts },
        clock = { 0L }
    )

    private fun ScorekeepingViewModel.add(side: Side, times: Int = 1) = repeat(times) { addPoint(side) }

    @Test
    fun undoAcrossTheIntervalPoint() {
        val vm = board()
        vm.add(Side.A, 7); vm.add(Side.B, 5)
        assertNull(vm.prompt)
        vm.add(Side.A) // 8–5
        val first = assertNotNull(vm.prompt)
        assertTrue(first.fresh)
        assertTrue(vm.claimPromptHaptic(first))
        assertFalse(vm.claimPromptHaptic(first), "buzzes once")

        vm.undo() // 7–5: the moment is gone, so is the banner
        assertNull(vm.prompt)

        vm.add(Side.A) // 8–5 again: the same moment, shown but not announced again
        val again = assertNotNull(vm.prompt)
        assertFalse(again.fresh)
        assertFalse(vm.claimPromptHaptic(again))
        assertFalse(vm.claimPromptSpeech(again))

        vm.undo(); vm.add(Side.B) // 7–6: re-armed
        assertNull(vm.prompt)
        vm.add(Side.A) // 8–6: a new crossing prompts
        val rearmed = assertNotNull(vm.prompt)
        assertTrue(rearmed.fresh)
        assertTrue(vm.claimPromptSpeech(rearmed))

        vm.add(Side.B) // play resumed
        assertNull(vm.prompt)
    }

    @Test
    fun removingAPointBelowTheIntervalReArmsIt() {
        val vm = board()
        vm.add(Side.A, 8)
        assertNotNull(vm.prompt)
        vm.removePoint(Side.A)
        assertNull(vm.prompt)
        vm.add(Side.B)
        vm.add(Side.A) // 8–1
        assertTrue(assertNotNull(vm.prompt).fresh)
    }

    @Test
    fun undoingAGameWinningPointDropsTheBreak() {
        val vm = board()
        vm.add(Side.A, 15)
        val breakPrompt = assertNotNull(vm.prompt)
        assertTrue(breakPrompt.events.contains(MatchEvent.GameBreak()))
        assertEquals(120, breakPrompt.seconds)
        assertEquals(120, breakPrompt.secondsLeft(0))
        assertEquals(0, breakPrompt.secondsLeft(500_000))
        vm.undo()
        assertNull(vm.prompt)
        assertEquals(14, vm.score.pointsA)
    }

    @Test
    fun promptsCanBeTurnedOff() {
        val vm = board(prompts = false)
        vm.add(Side.A, 15)
        assertNull(vm.prompt)
        assertTrue(vm.score.endsSwapped, "the court diagram still follows the ends")
    }

    @Test
    fun announcementText() {
        val deciding = MatchPrompt(1, listOf(MatchEvent.MidGameInterval(), MatchEvent.ChangeEnds(true)), 2, 0, true)
        assertEquals("Interval. Change ends.", deciding.announcement)
        assertNull(MatchPrompt(2, listOf(MatchEvent.MatchOver(Side.A)), 2, 0, true).announcement)
    }

    @Test
    fun theScoreboardStartsOnTheGivenFormatAndReportsChanges() {
        val changes = mutableListOf<ScoreConfig>()
        val vm = ScorekeepingViewModel(repositoryProvider = { null }, initialConfig = bwf21, onConfigChange = { changes += it })
        assertEquals(ScoringFormat.BWF_21, vm.score.config.format)
        vm.setFormat(ScoringFormat.BWF_15)
        assertEquals(bwf15, vm.score.config)
        vm.setFormat(ScoringFormat.CUSTOM) // keeps the current settings
        vm.setMatchType(MatchType.DOUBLES)
        assertEquals(listOf(bwf15, bwf15.copy(matchType = MatchType.DOUBLES)), changes)
    }

    @Test
    fun theClosedSettingsCardSaysHowTheMatchIsSetUp() {
        val names = PlayerNames().withName(0, "Dillon").withName(2, "Sam")
        assertEquals("Singles • BWF 3×15 • Dillon v Sam", matchSetupSummary(bwf15, names))
        assertEquals("Singles • Best of 1 to 11 • Dillon v Sam", matchSetupSummary(bwf15.copy(bestOf = 1, targetPoints = 11), names))
    }
}
