package com.example.badmintonbuddy

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Shared builders for progress tests: local dates are turned into UTC millis with a given offset rule. */
internal object ProgressFixtures {
    const val HOUR = 3_600_000L

    /** Epoch day for a civil date (inverse of [LocalDays.civil]). */
    fun epochDay(year: Int, month: Int, day: Int): Long {
        val y = (if (month <= 2) year - 1 else year).toLong()
        val era = y.floorDiv(400L)
        val yoe = y - era * 400
        val mp = (month + 9) % 12
        val doy = (153 * mp + 2) / 5 + day - 1
        val doe = yoe * 365 + yoe / 4 - yoe / 100 + doy
        return era * 146_097 + doe - 719_468
    }

    /** UK rules for 2026: BST (UTC+1) from 29 Mar 01:00 UTC until 25 Oct 01:00 UTC. */
    val uk = UtcOffsetAt { utc ->
        val start = epochDay(2026, 3, 29) * LocalDays.DAY_MILLIS + HOUR
        val end = epochDay(2026, 10, 25) * LocalDays.DAY_MILLIS + HOUR
        if (utc in start until end) HOUR else 0L
    }

    /** UTC millis for a local wall-clock time under [tz]. */
    fun at(year: Int, month: Int, day: Int, hour: Int = 12, minute: Int = 0, tz: UtcOffsetAt = UtcOffsetAt.fixed(0)): Long {
        val local = epochDay(year, month, day) * LocalDays.DAY_MILLIS + hour * HOUR + minute * 60_000L
        return local - tz.offsetMillis(local - tz.offsetMillis(local))
    }

    private var nextId = 1L

    fun session(
        millis: Long,
        sensor: Boolean? = true,
        average: Float? = 2.0f,
        top: Float? = average?.let { it + 1f },
        movesPerMinute: Float? = null,
        reps: Int = 20,
        activeSeconds: Long? = 60L,
        perDirection: List<DirectionSpeed> = emptyList(),
        reactions: ReactionSummary? = null
    ) = TrainingSessionDetail(
        id = nextId++,
        completedAtMillis = millis,
        goalMode = "Reps",
        totalSets = 1,
        totalReps = reps,
        paceSeconds = 2f,
        zonesCount = 6,
        hasDetails = activeSeconds != null,
        activeSeconds = activeSeconds,
        goalDescription = null,
        directions = CourtDirection.entries,
        fakeCuesEnabled = false,
        sensorActive = sensor,
        movementPulses = null,
        movesPerMinute = movesPerMinute,
        measuredMoves = perDirection.sumOf { it.moves },
        averageSpeedMs = average,
        topSpeedMs = top,
        perDirection = perDirection,
        reactions = reactions
    )

    fun match(
        millis: Long,
        a: String,
        b: String,
        aWins: Boolean = true,
        completed: Boolean = true,
        doublesPartners: Pair<String, String>? = null,
        createdMillis: Long = millis
    ): SavedMatch {
        val sets = if (aWins) listOf(FinishedSet(21, 15), FinishedSet(21, 18)) else listOf(FinishedSet(15, 21), FinishedSet(18, 21))
        val doubles = doublesPartners != null
        return SavedMatch(
            id = nextId++,
            createdAtMillis = createdMillis,
            updatedAtMillis = millis,
            config = ScoreConfig(matchType = if (doubles) MatchType.DOUBLES else MatchType.SINGLES),
            names = PlayerNames(
                listOf(a, doublesPartners?.first ?: "", b, doublesPartners?.second ?: "")
            ),
            sets = sets,
            completed = completed
        )
    }
}

class ProgressStatsTest {
    private val utc = UtcOffsetAt.fixed(0)
    private fun s(millis: Long, average: Float? = 2.0f, sensor: Boolean? = true, top: Float? = average?.let { it + 1f }) =
        ProgressFixtures.session(millis, sensor = sensor, average = average, top = top)
    private fun at(y: Int, m: Int, d: Int, h: Int = 12, min: Int = 0, tz: UtcOffsetAt = utc) = ProgressFixtures.at(y, m, d, h, min, tz)

    // ---------- calendar ----------

    @Test
    fun civilDatesRoundTripAndWeeksStartOnMonday() {
        val day = ProgressFixtures.epochDay(2026, 11, 30)
        assertEquals(CivilDate(2026, 11, 30), LocalDays.civil(day))
        assertEquals(CivilDate(2024, 2, 29), LocalDays.civil(ProgressFixtures.epochDay(2024, 2, 29)))
        assertEquals(day, LocalDays.mondayOf(day)) // 30 Nov 2026 is a Monday
        assertEquals(day, LocalDays.mondayOf(day + 6)) // …and Sunday 6 Dec is in its week
        assertEquals(day - 7, LocalDays.mondayOf(day - 1))
        assertEquals("3 Nov", LocalDays.dayMonth(ProgressFixtures.epochDay(2025, 11, 3)))
    }

    @Test
    fun weeklyBucketsSplitAtSundayToMondayMidnight() {
        val now = at(2026, 11, 30, 18)
        val sunday = s(at(2026, 11, 29, 23, 59), average = 2.0f)
        val monday = s(at(2026, 11, 30, 0, 1), average = 3.0f)
        val report = ProgressStats.report(listOf(sunday, monday), emptyList(), ProgressRange.LAST_4_WEEKS, now, utc, "Me")
        assertEquals(4, report.speed.single().weeks.size)
        assertEquals(listOf("9 Nov", "16 Nov", "23 Nov", "30 Nov"), report.speed.single().weeks.map { it.label })
        assertEquals(2.0f, report.speed.single().weeks[2].averageMs)
        assertEquals(3.0f, report.speed.single().weeks[3].averageMs)
    }

    @Test
    fun localOffsetPlacesSessionsOnTheirLocalDayAcrossTheOctoberClockChange() {
        val uk = ProgressFixtures.uk
        // 00:30 BST on Monday 19 Oct 2026 is still Sunday 18 Oct in UTC.
        val earlyMonday = at(2026, 10, 19, 0, 30, uk)
        assertEquals(ProgressFixtures.epochDay(2026, 10, 19), LocalDays.epochDay(earlyMonday, uk))
        assertEquals(ProgressFixtures.epochDay(2026, 10, 18), LocalDays.epochDay(earlyMonday, utc))
        // After the clocks go back (25 Oct), 23:30 Sunday local is 23:30 UTC: same day, same week.
        val lateSunday = at(2026, 10, 25, 23, 30, uk)
        val now = at(2026, 11, 1, 12, 0, uk)
        val report = ProgressStats.report(
            listOf(s(earlyMonday, 2.0f), s(lateSunday, 3.0f)), emptyList(), ProgressRange.LAST_4_WEEKS, now, uk, "Me"
        )
        val week19 = report.speed.single().weeks.single { it.label == "19 Oct" }
        assertEquals(2, week19.sessions)
        assertEquals(2.5f, week19.averageMs)
        assertNull(report.speed.single().weeks.single { it.label == "12 Oct" }.averageMs)
    }

    @Test
    fun localOffsetHandlesTheMarchClockChange() {
        val uk = ProgressFixtures.uk
        // 00:30 BST on Monday 30 Mar 2026 = 23:30 UTC on Sunday 29 Mar (the day the clocks went forward).
        val monday = at(2026, 3, 30, 0, 30, uk)
        val sundayBeforeChange = at(2026, 3, 29, 0, 30, uk) // still GMT
        val now = at(2026, 4, 1, 12, 0, uk)
        val report = ProgressStats.report(
            listOf(s(monday, 3.0f), s(sundayBeforeChange, 2.0f)), emptyList(), ProgressRange.LAST_4_WEEKS, now, uk, "Me"
        )
        assertEquals(3.0f, report.speed.single().weeks.single { it.label == "30 Mar" }.averageMs)
        assertEquals(2.0f, report.speed.single().weeks.single { it.label == "23 Mar" }.averageMs)
        assertEquals(ProgressFixtures.epochDay(2026, 3, 30), LocalDays.epochDay(LocalDays.startOfDayUtc(ProgressFixtures.epochDay(2026, 3, 30), uk), uk))
    }

    @Test
    fun rangesCoverTheRightNumberOfWeeks() {
        val today = ProgressFixtures.epochDay(2026, 11, 30)
        assertEquals(4, ProgressStats.weeksFor(ProgressRange.LAST_4_WEEKS, today, null).size)
        assertEquals(12, ProgressStats.weeksFor(ProgressRange.LAST_12_WEEKS, today, null).size)
        assertEquals(1, ProgressStats.weeksFor(ProgressRange.ALL_TIME, today, null).size)
        assertEquals(54, ProgressStats.weeksFor(ProgressRange.ALL_TIME, today, today - 365).size) // 30 Nov 2025 was a Sunday
        assertEquals(0L, ProgressStats.loadFromMillis(ProgressRange.ALL_TIME, at(2026, 11, 30), utc))
        // 4-week view still loads 8 weeks back for the headline.
        val from = ProgressStats.loadFromMillis(ProgressRange.LAST_4_WEEKS, at(2026, 11, 30), utc)
        assertTrue(from <= at(2026, 10, 12, 0, 0))
    }

    // ---------- speed & rate ----------

    @Test
    fun zeroNullAndSensorOffSpeedsAreExcludedAndEmptyWeeksAreGaps() {
        val now = at(2026, 11, 30, 18)
        val sessions = listOf(
            s(at(2026, 11, 30, 9), average = 2.4f),
            s(at(2026, 11, 30, 10), average = 0f),
            s(at(2026, 11, 30, 11), average = null),
            s(at(2026, 11, 30, 12), average = 5.0f, sensor = false),
            s(at(2026, 11, 30, 13), average = 5.0f, sensor = null), // legacy summary-only row
            s(at(2026, 11, 16, 9), average = 2.0f)
        )
        val speed = ProgressStats.report(sessions, emptyList(), ProgressRange.LAST_4_WEEKS, now, utc, "").speed.single().weeks
        assertEquals(listOf(null, 2.0f, null, 2.4f), speed.map { it.averageMs })
        assertEquals(1, speed[3].sessions)
        assertEquals(3.4f, speed[3].topMs)
        assertNull(speed[2].topMs)
    }

    @Test
    fun weeklySpeedIsTheMeanOfSessionAveragesAndTheBestTop() {
        val now = at(2026, 11, 30, 18)
        val sessions = listOf(
            s(at(2026, 11, 30, 9), average = 2.0f, top = 3.0f),
            s(at(2026, 11, 30, 10), average = 3.0f, top = 4.5f)
        )
        val week = ProgressStats.report(sessions, emptyList(), ProgressRange.LAST_4_WEEKS, now, utc, "").speed.single().weeks.last()
        assertEquals(2.5f, week.averageMs)
        assertEquals(4.5f, week.topMs)
    }

    @Test
    fun movesPerMinuteUsesOnlySessionsThatHaveIt() {
        val now = at(2026, 11, 30, 18)
        val sessions = listOf(
            ProgressFixtures.session(at(2026, 11, 30, 9), movesPerMinute = 30f),
            ProgressFixtures.session(at(2026, 11, 30, 10), movesPerMinute = 40f),
            ProgressFixtures.session(at(2026, 11, 30, 11), movesPerMinute = null),
            ProgressFixtures.session(at(2026, 11, 30, 12), movesPerMinute = 0f)
        )
        val rate = ProgressStats.report(sessions, emptyList(), ProgressRange.LAST_4_WEEKS, now, utc, "").rate
        assertEquals(35f, rate.last().movesPerMinute)
        assertEquals(2, rate.last().sessions)
        assertNull(rate.first().movesPerMinute)
    }

    // ---------- corners ----------

    private fun cornerSession(vararg speeds: Pair<CourtDirection, Pair<Int, Float>>) =
        ProgressFixtures.session(
            at(2026, 11, 30),
            perDirection = speeds.map { (d, mv) -> DirectionSpeed(d, mv.first, mv.second, mv.second + 0.5f) }
        )

    @Test
    fun aCornerAndTheOneOppositeNeedFiveMovesOverThreeSessions() {
        val (bl, br) = CourtDirection.BACK_LEFT to CourtDirection.BACK_RIGHT
        // Two sessions only: not enough even with plenty of moves.
        val two = List(2) { cornerSession(bl to (5 to 2.5f), br to (5 to 1.5f)) }
        assertEquals(CornerVerdict.NOT_ENOUGH_DATA, ProgressStats.cornerComparison(two).verdict)
        // Three sessions but Back-Right only has 4 moves.
        val fewMoves = List(3) { cornerSession(bl to (3 to 2.5f)) } + listOf(cornerSession(br to (4 to 1.5f)))
        val fewResult = ProgressStats.cornerComparison(fewMoves)
        assertEquals(CornerVerdict.NOT_ENOUGH_DATA, fewResult.verdict)
        assertNull(fewResult.weakest)
        // Both corners qualify.
        val enough = List(3) { cornerSession(bl to (2 to 2.5f), br to (2 to 1.5f)) }
        val result = ProgressStats.cornerComparison(enough)
        assertEquals(CornerVerdict.WEAKEST, result.verdict)
        assertEquals(br, result.weakest)
        assertEquals(0.4f, result.gap, 0.001f)
        assertEquals(6, result.corners.size)
        assertEquals(1.5f, result.corners.single { it.direction == br }.averageMs)
        assertEquals(6, result.corners.single { it.direction == br }.moves)
        assertNull(result.corners.single { it.direction == CourtDirection.MIDDLE_LEFT }.averageMs)
        // A corner that is hardly trained doesn't hold up the others.
        assertEquals(br, ProgressStats.cornerComparison(enough + cornerSession(CourtDirection.FRONT_LEFT to (1 to 0.5f))).weakest)
    }

    @Test
    fun aShortMoveToTheMiddleIsNotAWeakCorner() {
        // The middle corners are the slowest of all, but as quick as each other. Back-Left lags behind Back-Right.
        val speeds = listOf(2.4f, 2.4f, 1.4f, 1.4f, 2.3f, 2.9f)
        val result = ProgressStats.cornerComparison(
            List(3) { cornerSession(*CourtDirection.entries.zip(speeds) { corner, speed -> corner to (3 to speed) }.toTypedArray()) }
        )
        assertEquals(CourtDirection.BACK_LEFT, result.weakest)
        assertEquals("Your weakest corner is Back-Left: 21% slower than Back-Right.", ProgressText.cornerHint(result))
    }

    @Test
    fun cornerAveragesAreWeightedByMoves() {
        val fl = CourtDirection.FRONT_LEFT
        val sessions = listOf(cornerSession(fl to (1 to 1.0f)), cornerSession(fl to (3 to 3.0f)))
        assertEquals(2.5f, ProgressStats.cornerComparison(sessions).corners.first().averageMs)
    }

    @Test
    fun aSingleMeasuredCornerIsNotEnoughToCompare() {
        val sessions = List(3) { cornerSession(CourtDirection.FRONT_LEFT to (5 to 2f)) }
        assertEquals(CornerVerdict.NOT_ENOUGH_DATA, ProgressStats.cornerComparison(sessions).verdict)
    }

    @Test
    fun equalGapsAreTiedAndSmallOnesDontCount() {
        val (fl, fr) = CourtDirection.FRONT_LEFT to CourtDirection.FRONT_RIGHT
        val (bl, br) = CourtDirection.BACK_LEFT to CourtDirection.BACK_RIGHT
        fun compare(vararg speeds: Pair<CourtDirection, Float>) =
            ProgressStats.cornerComparison(List(3) { cornerSession(*speeds.map { (corner, speed) -> corner to (2 to speed) }.toTypedArray()) })
        val tied = compare(fl to 2.0f, fr to 2.5f, bl to 3.0f, br to 2.4f)
        assertEquals(CornerVerdict.TIED, tied.verdict)
        assertNull(tied.weakest)
        assertEquals(listOf(fl, br), tied.tiedSlowest)
        assertEquals(CornerVerdict.ALL_EQUAL, compare(fl to 2.0f, fr to 2.0f).verdict)
        val close = compare(fl to 2.4f, fr to 2.5f, bl to 3.0f, br to 3.0f)
        assertEquals(CornerVerdict.ALL_EQUAL, close.verdict, "4% is within what the phone can measure")
        assertNull(close.weakest)
    }

    @Test
    fun eachMixOfCornersHasASpeedTrendOfItsOwn() {
        val now = at(2026, 11, 30, 18)
        val front = CourtDirection.FRONT_ONLY.toList()
        val sessions = listOf(
            s(at(2026, 11, 10), 3f), s(at(2026, 11, 18), 3f), s(at(2026, 11, 30), 3f),
            s(at(2026, 11, 30), 1.5f).copy(directions = front), s(at(2026, 11, 24), 1.5f).copy(directions = front),
            s(at(2026, 11, 30), 9f).copy(directions = emptyList())
        )
        val trends = ProgressStats.report(sessions, emptyList(), ProgressRange.LAST_4_WEEKS, now, utc, "").speed
        assertEquals(listOf(CourtDirection.ALL, front.toSet()), trends.map { it.corners }, "the one with the most weeks first")
        assertEquals(listOf(3f, 3f, null, 3f), trends[0].weeks.map { it.averageMs })
        assertEquals(listOf(null, null, 1.5f, 1.5f), trends[1].weeks.map { it.averageMs })
    }

    @Test
    fun aMixOfCornersHasAShortName() {
        assertEquals("All corners", cornerSetText(CourtDirection.ALL))
        assertEquals("Front", cornerSetText(CourtDirection.FRONT_ONLY))
        assertEquals("Middle and back", cornerSetText(CourtDirection.BACK_ONLY + CourtDirection.MIDDLE_ONLY))
        assertEquals("Front-Left, Back-Right", cornerSetText(setOf(CourtDirection.BACK_RIGHT, CourtDirection.FRONT_LEFT)))
    }

    // ---------- consistency ----------

    @Test
    fun streaksCountLocalDaysAcrossMidnight() {
        val tz = UtcOffsetAt.fixed(-5 * ProgressFixtures.HOUR) // local = UTC-5
        // 23:30 local on the 28th is 04:30 UTC on the 29th: it must still count for the 28th.
        val times = listOf(at(2026, 11, 28, 23, 30, tz), at(2026, 11, 29, 0, 15, tz), at(2026, 11, 30, 8, 0, tz))
        val days = times.map { LocalDays.epochDay(it, tz) }.toSet()
        assertEquals(3, days.size)
        val today = ProgressFixtures.epochDay(2026, 11, 30)
        assertEquals(3, ProgressStats.currentStreak(days, today))
    }

    @Test
    fun aMissedDayResetsTheCurrentStreakButTheLongestIsKept() {
        val d = { day: Int -> ProgressFixtures.epochDay(2026, 11, day) }
        val days = setOf(d(10), d(11), d(12), d(13), d(14), /* gap 15 */ d(16), d(17))
        assertEquals(2, ProgressStats.currentStreak(days, d(17)))
        assertEquals(2, ProgressStats.currentStreak(days, d(18))) // nothing yet today: yesterday still counts
        assertEquals(0, ProgressStats.currentStreak(days, d(19))) // a whole day missed
        assertEquals(5, ProgressStats.longestStreak(days))
        assertEquals(0, ProgressStats.longestStreak(emptySet()))
    }

    @Test
    fun homeAndProgressCountTheSameWeek() {
        val now = at(2026, 12, 2, 18) // a Wednesday
        val sessions = listOf(s(at(2026, 12, 1)), s(at(2026, 11, 30)), s(at(2026, 11, 29))) // Tue, Mon, and last Sunday
        val matches = listOf(ProgressFixtures.match(at(2026, 12, 2), "Me", "Lin"), ProgressFixtures.match(at(2026, 11, 28), "Me", "Lin"))
        val glance = ProgressStats.weekGlance(sessions, matches, now, utc)
        val progress = ProgressStats.report(sessions, matches, ProgressRange.LAST_4_WEEKS, now, utc, "Me").consistency
        assertEquals(progress.sessionsThisWeek, glance.sessions)
        assertEquals(progress.matchesThisWeek, glance.matches)
        assertEquals(progress.currentStreakDays, glance.streakDays)
        assertEquals(2, glance.sessions)
        assertEquals(40, glance.reps)
        assertEquals(1, glance.matches)
        assertEquals(5, glance.streakDays)
        assertTrue(glance.hasHistory)
        assertEquals(false, ProgressStats.weekGlance(emptyList(), emptyList(), now, utc).hasHistory)
    }

    @Test
    fun consistencyTotalsCoverTheRangeAndThisWeekStartsMonday() {
        val now = at(2026, 12, 2, 18) // Wednesday
        val sessions = listOf(
            ProgressFixtures.session(at(2026, 11, 30, 9), reps = 20, activeSeconds = 90),
            ProgressFixtures.session(at(2026, 12, 2, 9), reps = 30, activeSeconds = 150),
            ProgressFixtures.session(at(2026, 11, 29, 9), reps = 10, activeSeconds = null), // Sunday, legacy row
            ProgressFixtures.session(at(2026, 6, 1, 9), reps = 99) // outside 4 weeks
        )
        val matches = listOf(ProgressFixtures.match(at(2026, 12, 1), "Me", "Sam"))
        val c = ProgressStats.report(sessions, matches, ProgressRange.LAST_4_WEEKS, now, utc, "Me").consistency
        assertEquals(2, c.sessionsThisWeek)
        assertEquals(1, c.matchesThisWeek)
        assertEquals(3, c.totalSessions)
        assertEquals(60, c.totalReps)
        assertEquals(4L, c.activeMinutes)
        assertEquals(4, c.currentStreakDays) // 29 Nov – 2 Dec, the match fills 1 Dec
        assertEquals(4, c.longestStreakDays)
    }

    // ---------- headline ----------

    private fun headlineSessions(recent: List<Float>, previous: List<Float>): List<TrainingSessionDetail> {
        // Today is Mon 30 Nov 2026: recent = 9 Nov – 30 Nov, previous = 12 Oct – 8 Nov.
        return recent.mapIndexed { i, v -> cornered(at(2026, 11, 10 + i), CourtDirection.FRONT_LEFT to v) } +
            previous.mapIndexed { i, v -> cornered(at(2026, 10, 13 + i), CourtDirection.FRONT_LEFT to v) }
    }

    /** A drill with 5 moves to each of [speeds]. */
    private fun cornered(millis: Long, vararg speeds: Pair<CourtDirection, Float>) = ProgressFixtures.session(
        millis, average = speeds.map { it.second }.average().toFloat(), perDirection = speeds.map { (corner, v) -> DirectionSpeed(corner, 5, v, v + 1f) }
    )

    @Test
    fun headlineComparesTheSameCorners() {
        val today = ProgressFixtures.epochDay(2026, 11, 30)
        val (net, back) = CourtDirection.FRONT_LEFT to CourtDirection.BACK_LEFT
        // Only the mix changed: from the net to the quicker runs to the back.
        val before = List(3) { cornered(at(2026, 10, 13 + it), net to 2f, back to 3f) } + List(3) { cornered(at(2026, 10, 20 + it), net to 2f) }
        val after = List(3) { cornered(at(2026, 11, 10 + it), net to 2f, back to 3f) } + List(3) { cornered(at(2026, 11, 20 + it), back to 3f) }
        assertEquals("Average speed steady at 2.5 m/s compared with the previous 4 weeks", ProgressStats.headline(before + after, today, utc)?.text)
        assertNull(ProgressStats.headline(before.takeLast(3) + after.takeLast(3), today, utc), "no corner in common")
    }

    @Test
    fun headlineNeedsThreeQualifyingSessionsInBothPeriods() {
        val today = ProgressFixtures.epochDay(2026, 11, 30)
        assertNull(ProgressStats.headline(headlineSessions(listOf(2f, 2f, 2f), listOf(2f, 2f)), today, utc))
        assertNull(ProgressStats.headline(headlineSessions(listOf(2f, 2f), listOf(2f, 2f, 2f)), today, utc))
        // Sensor-off sessions don't count toward the three.
        val withOff = headlineSessions(listOf(2f, 2f), listOf(2f, 2f, 2f)) + s(at(2026, 11, 20), 9f, sensor = false)
        assertNull(ProgressStats.headline(withOff, today, utc))
    }

    @Test
    fun headlineWordingAndSign() {
        val today = ProgressFixtures.epochDay(2026, 11, 30)
        val up = ProgressStats.headline(headlineSessions(listOf(2.4f, 2.4f, 2.4f), listOf(2.1f, 2.1f, 2.1f)), today, utc)!!
        assertEquals("Average speed up 0.3 m/s compared with the previous 4 weeks", up.text)
        val down = ProgressStats.headline(headlineSessions(listOf(2.0f, 2.0f, 2.0f), listOf(2.5f, 2.5f, 2.5f)), today, utc)!!
        assertEquals("Average speed down 0.5 m/s compared with the previous 4 weeks", down.text)
        val steady = ProgressStats.headline(headlineSessions(listOf(2.42f, 2.4f, 2.4f), listOf(2.4f, 2.4f, 2.4f)), today, utc)!!
        assertEquals("Average speed steady at 2.4 m/s compared with the previous 4 weeks", steady.text)
        assertEquals(3, up.recentSessions)
    }

    // ---------- matches ----------

    @Test
    fun playerSideIsFoundFromTheProfileName() {
        val m = ProgressFixtures.match(at(2026, 11, 1), "  dillon ", "Sam")
        assertEquals(Side.A, ProgressStats.playerSide(m, "Dillon"))
        assertEquals(Side.B, ProgressStats.playerSide(ProgressFixtures.match(at(2026, 11, 1), "Sam", "Dillon"), "Dillon"))
        assertNull(ProgressStats.playerSide(m, ""))
        assertNull(ProgressStats.playerSide(ProgressFixtures.match(at(2026, 11, 1), "", ""), "Player 1"))
        assertNull(ProgressStats.playerSide(ProgressFixtures.match(at(2026, 11, 1), "Dillon", "Dillon"), "Dillon"))
        val doubles = ProgressFixtures.match(at(2026, 11, 1), "Ann", "Bo", doublesPartners = "Dillon" to "Cy")
        assertEquals(Side.A, ProgressStats.playerSide(doubles, "dillon"))
    }

    @Test
    fun winRatePerMonthCountsOnlyIdentifiableDecidedMatches() {
        val matches = listOf(
            ProgressFixtures.match(at(2026, 10, 5), "Me", "Sam", aWins = true),
            ProgressFixtures.match(at(2026, 10, 6), "Sam", "Me", aWins = true), // Me on side B lost
            ProgressFixtures.match(at(2026, 11, 2), "Me", "Kim", aWins = true),
            ProgressFixtures.match(at(2026, 11, 3), "Me", "Kim", completed = false),
            ProgressFixtures.match(at(2026, 11, 4), "Ann", "Kim")
        )
        val trends = ProgressStats.matchTrends(matches, "me", utc)
        assertEquals(listOf("Oct 2026", "Nov 2026"), trends.monthly.map { it.label })
        assertEquals(1 to 1, trends.monthly[0].wins to trends.monthly[0].losses)
        assertEquals(1f, trends.monthly[1].winRate)
        assertEquals(3, trends.countedMatches)
        assertEquals(1, trends.unidentifiedMatches)
    }

    @Test
    fun opponentRecordsNeedThreeMatchesAndAreFromThePlayersView() {
        val matches = listOf(
            // Zed sorts after "me", Abe sorts before it: both orientations of HeadToHead are exercised.
            ProgressFixtures.match(at(2026, 11, 1), "Me", "Zed", aWins = true),
            ProgressFixtures.match(at(2026, 11, 2), "Zed", "Me", aWins = true),
            ProgressFixtures.match(at(2026, 11, 3), "Me", "zed", aWins = true),
            ProgressFixtures.match(at(2026, 11, 4), "Abe", "Me", aWins = false),
            ProgressFixtures.match(at(2026, 11, 5), "Me", "Abe", aWins = false),
            ProgressFixtures.match(at(2026, 11, 6), "Me", "Abe", aWins = false),
            ProgressFixtures.match(at(2026, 11, 7), "Me", "Kim", aWins = true),
            ProgressFixtures.match(at(2026, 11, 8), "Me", "Kim", aWins = true)
        )
        val opponents = ProgressStats.matchTrends(matches, "Me", utc).opponents
        assertEquals(2, opponents.size) // Kim has only 2 matches
        val abe = opponents.single { it.opponent == "Abe" }
        assertEquals(1 to 2, abe.wins to abe.losses)
        val zed = opponents.single { it.opponent.lowercase() == "zed" }
        assertEquals(2 to 1, zed.wins to zed.losses)
    }

    // ---------- text ----------

    @Test
    fun speedSummaryDescribesTheTrend() {
        val weeks = listOf(
            SpeedWeek(0, "3 Nov", 2.1f, 3.0f, 1),
            SpeedWeek(7, "10 Nov", null, null, 0),
            SpeedWeek(14, "17 Nov", 2.8f, 4.2f, 2),
            SpeedWeek(21, "24 Nov", 2.6f, 3.9f, 1)
        )
        assertEquals(
            "Average speed, last 12 weeks: rose from 2.1 to 2.6 m/s; best week 17 Nov. Top speed peaked at 4.2 m/s in the week of 17 Nov.",
            ProgressText.speedSummary(ProgressRange.LAST_12_WEEKS, weeks)
        )
        assertEquals("Moves per minute, last 4 weeks: no data yet.", ProgressText.rateSummary(ProgressRange.LAST_4_WEEKS, emptyList()))
    }

    private fun reactionSession(vararg corners: Pair<CourtDirection, Pair<Int, Int>>, speeds: Map<CourtDirection, Float> = emptyMap()) =
        ProgressFixtures.session(
            ProgressFixtures.at(2026, 11, 3),
            perDirection = speeds.map { (corner, speed) -> DirectionSpeed(corner, 5, speed, speed) },
            reactions = ReactionSummary(400, 300, 10, 0, 0, corners.map { (corner, r) -> CornerReaction(corner, r.first, r.second) }, 0, 0)
        )

    @Test
    fun weakestCornerGoesBySpeedWhateverTheReactionTimes() {
        val quickFeet = CourtDirection.BACK_LEFT
        val slowFeet = CourtDirection.BACK_RIGHT
        val speeds = mapOf(quickFeet to 3f, slowFeet to 1.5f)
        // The corner with the quicker feet has the slower reaction, so the two measures disagree.
        val comparison = ProgressStats.cornerComparison(List(4) { reactionSession(quickFeet to (5 to 700), slowFeet to (5 to 400), speeds = speeds) })
        assertEquals(slowFeet, comparison.weakest)
        assertEquals("Your weakest corner is Back-Right: 50% slower than Back-Left.", ProgressText.cornerHint(comparison))
        assertTrue("Back-Left 3.0 m/s" in ProgressText.cornerSummary(ProgressRange.DEFAULT, comparison))
        assertEquals(CornerReactionTotal(700, 20), comparison.corners.first { it.direction == quickFeet }.reaction, "still shown")

        val reactionsOnly = ProgressStats.cornerComparison(List(4) { reactionSession(quickFeet to (5 to 700), slowFeet to (5 to 400)) })
        assertEquals(CornerVerdict.NOT_ENOUGH_DATA, reactionsOnly.verdict)
    }

    @Test
    fun reactionTrendAveragesSessionMediansByWeek() {
        val tz = UtcOffsetAt.fixed(0)
        fun drill(day: Int, median: Int?) = ProgressFixtures.session(
            ProgressFixtures.at(2026, 11, day), reactions = ReactionSummary(median, median, 0, 0, 0, emptyList(), 0, 0)
        )
        val weeks = listOf(2, 9, 16).map { ProgressFixtures.epochDay(2026, 11, it) }
        val sessions = listOf(drill(3, 500), drill(4, 400), drill(10, null), ProgressFixtures.session(ProgressFixtures.at(2026, 11, 11)), drill(17, 380))
        val trend = ProgressStats.reactionTrend(sessions, weeks, tz)
        assertEquals(listOf(450f, null, 380f), trend.map { it.medianMs })
        assertEquals(listOf(2, 0, 1), trend.map { it.sessions })
        assertEquals(
            "Reaction time, last 12 weeks: improved from 450 to 380 ms; best week 16 Nov. Lower is quicker.",
            ProgressText.reactionSummary(ProgressRange.LAST_12_WEEKS, trend)
        )
    }
}
