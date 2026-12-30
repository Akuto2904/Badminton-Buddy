package com.example.badmintonbuddy

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ShareCardsTest {
    private val utc = UtcOffsetAt.fixed(0)
    private val singles = PlayerNames(listOf("Sam", "", "Priya", ""))
    private val games = listOf(FinishedSet(15, 11), FinishedSet(13, 15), FinishedSet(21, 20))

    private fun match(
        names: PlayerNames, includeNames: Boolean, type: MatchType = MatchType.SINGLES,
        sets: List<FinishedSet> = games, winner: Side? = Side.A
    ) = ShareCards.match(
        ScoreConfig.STANDARD_15.copy(matchType = type), sets, winner, names, DONE, includeNames, utc
    ).text()

    @Test
    fun drillTextWithoutAName() {
        assertEquals(
            "Footwork drill, 15 Jan 2027\n40 reps, 2 sets\nCorners: All 6\nTop speed: 4.2 m/s (est.)\n" +
                "Streak: 5 days\nShared from Badminton Buddy",
            ShareCards.drill(testDrill(topSpeed = 4.2f), streakDays = 5, playerName = null, tz = utc).text()
        )
    }

    @Test
    fun drillTextWithANameAndOnlyWhatWasMeasured() {
        val drill = testDrill(sets = 1).copy(
            totalReps = 1, directions = listOf(CourtDirection.FRONT_LEFT, CourtDirection.BACK_RIGHT), zonesCount = 2
        )
        assertEquals(
            "Footwork drill, 15 Jan 2027\n1 rep, 1 set\nPlayer: Dillon\nCorners: Front-Left, Back-Right\n" +
                "Streak: 1 day\nShared from Badminton Buddy",
            ShareCards.drill(drill, streakDays = 1, playerName = " Dillon ", tz = utc).text()
        )
        // Saved before corners were recorded.
        val legacy = ShareCards.drill(drill.copy(directions = emptyList()), 0, null, utc)
        assertEquals(listOf(ShareRow("Corners", "2")), legacy.rows)
    }

    @Test
    fun drillCardShowsReactionTimeOnlyWhenMeasured() {
        fun rows(median: Int?) = ShareCards.drill(
            testDrill().copy(reactions = ReactionSummary(median, median, 1, 0, 0, emptyList(), 0, 0)), 0, null, utc
        ).rows.map { it.label to it.value }
        assertTrue("Reaction time" to "412 ms (est.)" in rows(412))
        assertTrue(rows(null).none { it.first == "Reaction time" })
    }

    @Test
    fun matchTextWithAndWithoutNames() {
        assertEquals(
            "Badminton match, 15 Jan 2027\n2–1, Sam won\nSides: Sam v Priya\nGame 1: 15–11\nGame 2: 13–15\n" +
                "Game 3: 21–20\nFormat: Singles, BWF 3×15\nShared from Badminton Buddy",
            match(singles, includeNames = true)
        )
        val anonymous = match(singles, includeNames = false)
        assertTrue("2–1, Player 1 won\nSides: Player 1 v Player 2" in anonymous)
        assertFalse("Sam" in anonymous || "Priya" in anonymous)
    }

    @Test
    fun doublesTextNamesPairsOrTeams() {
        val names = PlayerNames(listOf("Sam", "Lin", "Priya", ""))
        val named = match(names, includeNames = true, type = MatchType.DOUBLES)
        assertTrue("Sam & Lin won\nSides: Sam & Lin v Priya & P4" in named, named)
        val anonymous = match(names, includeNames = false, type = MatchType.DOUBLES)
        assertTrue("Team A won\nSides: Team A v Team B" in anonymous, anonymous)
        assertTrue("Team A v Team B" in match(PlayerNames(), includeNames = true, type = MatchType.DOUBLES))
    }

    @Test
    fun aLevelSeriesHasNoWinner() {
        assertTrue("1–1, Level on games" in match(singles, true, sets = games.take(2), winner = null))
    }

    @Test
    fun namesAreOnlyOfferedWhenTheyWereEntered() {
        assertTrue(ShareCards.hasNames(singles, MatchType.SINGLES))
        assertFalse(ShareCards.hasNames(PlayerNames(), MatchType.DOUBLES))
        // A partner's name left over from doubles isn't on a singles card.
        assertFalse(ShareCards.hasNames(PlayerNames(listOf("", "Lin", "", "")), MatchType.SINGLES))
    }

    @Test
    fun theStreakIsTheOneOnTheDayOfTheWorkout() {
        val day = LocalDays.DAY_MILLIS
        val activity = listOf(DONE - 2 * day, DONE - day, DONE, DONE + day, DONE + 2 * day)
        assertEquals(3, ShareCards.streakOn(DONE, activity, utc))
        assertEquals(5, ShareCards.streakOn(DONE + 2 * day, activity, utc))
    }
}
