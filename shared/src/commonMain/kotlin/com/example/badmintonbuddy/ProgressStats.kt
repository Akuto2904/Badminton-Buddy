package com.example.badmintonbuddy

import kotlin.math.abs
import kotlin.math.roundToInt

/** The time ranges Progress can show. */
enum class ProgressRange(val label: String, val weeks: Int?, val phrase: String) {
    LAST_4_WEEKS("4 weeks", 4, "last 4 weeks"),
    LAST_12_WEEKS("12 weeks", 12, "last 12 weeks"),
    ALL_TIME("All time", null, "all time");

    companion object {
        val DEFAULT = LAST_12_WEEKS
        fun fromName(name: String?): ProgressRange = entries.firstOrNull { it.name == name } ?: DEFAULT
    }
}

data class SpeedWeek(
    val weekStartDay: Long,
    val label: String,
    /** Mean of the week's session averages; null = no qualifying session (a gap, not zero). */
    val averageMs: Float?,
    val topMs: Float?,
    val sessions: Int
)

/** The weekly speeds of drills that train the same [corners]. */
data class SpeedTrend(val corners: Set<CourtDirection>, val weeks: List<SpeedWeek>)

data class RateWeek(val weekStartDay: Long, val label: String, val movesPerMinute: Float?, val sessions: Int)

data class ReactionWeek(
    val weekStartDay: Long,
    val label: String,
    /** Mean of the week's session medians; null = no session with a reaction time. */
    val medianMs: Float?,
    val sessions: Int
)

data class CornerStat(
    val direction: CourtDirection,
    val averageMs: Float?,
    val moves: Int,
    val sessions: Int,
    /** Only shown, never compared. Null without a valid reaction to this corner. */
    val reaction: CornerReactionTotal? = null
)

enum class CornerVerdict { NOT_ENOUGH_DATA, WEAKEST, TIED, ALL_EQUAL }

/** Each corner is only compared with the one opposite: left with right, at the same depth. */
data class CornerComparison(
    /** All six corners in court order; [CornerStat.averageMs] is null when a corner has no measurements. */
    val corners: List<CornerStat>,
    val verdict: CornerVerdict,
    /** Set only when [verdict] is [CornerVerdict.WEAKEST]. */
    val weakest: CourtDirection?,
    /** The corners equally far behind the one opposite when [verdict] is [CornerVerdict.TIED]. */
    val tiedSlowest: List<CourtDirection> = emptyList(),
    /** How much slower the weakest or tied corners are than the ones opposite: 0.1 = 10%. */
    val gap: Float = 0f
)

data class Consistency(
    /** Workouts with drills; the drills of a training plan session count as one. */
    val sessionsThisWeek: Int,
    val matchesThisWeek: Int,
    val currentStreakDays: Int,
    val longestStreakDays: Int,
    val totalSessions: Int,
    val totalReps: Int,
    val activeMinutes: Long,
    val weeklyGoal: WeeklyGoal
)

data class MonthlyWinRate(val year: Int, val month: Int, val label: String, val wins: Int, val losses: Int) {
    val played: Int get() = wins + losses
    val winRate: Float get() = if (played == 0) 0f else wins.toFloat() / played
}

data class OpponentRecord(val opponent: String, val wins: Int, val losses: Int) {
    val played: Int get() = wins + losses
}

data class MatchTrends(
    val monthly: List<MonthlyWinRate>,
    val opponents: List<OpponentRecord>,
    /** Finished, decided matches in range where the player's side was identified. */
    val countedMatches: Int,
    /** Finished, decided matches in range where it wasn't (name not entered, or on both sides). */
    val unidentifiedMatches: Int
)

data class Headline(
    val text: String,
    val recentAverageMs: Float,
    val previousAverageMs: Float,
    val recentSessions: Int,
    val previousSessions: Int
)

/** What Today's "This week" card shows, worked out by [ProgressStats.weekGlance]. */
data class WeekGlance(
    /** Workouts with drills; the drills of a training plan session count as one. */
    val sessions: Int,
    val reps: Int,
    val matches: Int,
    val streakDays: Int,
    val weeklyGoal: WeeklyGoal,
    val headline: Headline?,
    /** False until the first drill or match, when there is nothing to count yet. */
    val hasHistory: Boolean
)

/** Everything the Progress screen shows, worked out by [ProgressStats.report]. */
data class ProgressReport(
    val range: ProgressRange,
    val todayEpochDay: Long,
    /** One for each set of corners with a measured speed, the one with the most to show first. */
    val speed: List<SpeedTrend>,
    val rate: List<RateWeek>,
    val reaction: List<ReactionWeek>,
    val corners: CornerComparison,
    val consistency: Consistency,
    val matches: MatchTrends,
    val headline: Headline?
)

/**
 * Progress aggregation: pure functions over stored sessions and matches. No database or UI code,
 * so every rule is covered by common tests. Days and weeks are local (weeks start on Monday).
 */
object ProgressStats {
    /** Weakest corner: a corner and the one opposite each need this many measured moves… */
    const val MIN_CORNER_MOVES = 5
    /** …spread over at least this many sessions. */
    const val MIN_CORNER_SESSIONS = 3
    /** …and this much between them. Less is within what the phone can measure. A starting value, not tuned on real drills. */
    const val MIN_CORNER_GAP = 0.05f
    /** Headline: both 4-week periods need this many sessions with a measured speed. */
    const val MIN_HEADLINE_SESSIONS = 3
    const val HEADLINE_WEEKS = 4
    /** Per-opponent records are shown from this many finished, decided matches. */
    const val MIN_OPPONENT_MATCHES = 3
    /** A trend chart needs this many weeks with data; fewer shows an empty state. */
    const val MIN_CHART_POINTS = 2
    /** Corners whose gaps differ by less than this are equally weak (stored speeds have 0.1 m/s resolution). */
    private const val TIE_EPSILON = 0.001f

    fun report(
        sessions: List<TrainingSessionDetail>,
        matches: List<SavedMatch>,
        range: ProgressRange,
        nowMillis: Long,
        tz: UtcOffsetAt,
        playerName: String,
        /** Every drill/match time used for streaks; defaults to the given sessions and matches. */
        activityMillis: List<Long>? = null,
        goalDays: Int = WeeklyGoal.DEFAULT_DAYS,
        planSessions: List<PlanSessionLog> = emptyList()
    ): ProgressReport {
        val today = LocalDays.epochDay(nowMillis, tz)
        val dayOf = { millis: Long -> LocalDays.epochDay(millis, tz) }
        val earliest = (sessions.map { dayOf(it.completedAtMillis) } + matches.map { dayOf(it.updatedAtMillis) }).minOrNull()
        val weeks = weeksFor(range, today, earliest)
        val firstDay = weeks.first()
        val inRange = sessions.filter { dayOf(it.completedAtMillis) in firstDay..today }
        val matchesInRange = matches.filter { dayOf(it.updatedAtMillis) in firstDay..today }
        val activity = activityMillis
            ?: (sessions.map { it.completedAtMillis } + matches.flatMap { listOf(it.createdAtMillis, it.updatedAtMillis) })
        return ProgressReport(
            range = range,
            todayEpochDay = today,
            speed = speedTrends(inRange, weeks, tz),
            rate = rateTrend(inRange, weeks, tz),
            reaction = reactionTrend(inRange, weeks, tz),
            corners = cornerComparison(inRange),
            consistency = consistency(sessions, inRange, matches, activity, today, tz, goalDays, planSessions),
            matches = matchTrends(matchesInRange, playerName, tz),
            headline = headline(sessions, today, tz)
        )
    }

    /** This week so far, counted as [report] counts it, so Today and Progress always agree. */
    fun weekGlance(
        sessions: List<TrainingSessionDetail>,
        matches: List<SavedMatch>,
        nowMillis: Long,
        tz: UtcOffsetAt,
        goalDays: Int = WeeklyGoal.DEFAULT_DAYS,
        planSessions: List<PlanSessionLog> = emptyList()
    ): WeekGlance {
        val today = LocalDays.epochDay(nowMillis, tz)
        val week = LocalDays.mondayOf(today)..today
        val activity = sessions.map { it.completedAtMillis } + matches.flatMap { listOf(it.createdAtMillis, it.updatedAtMillis) }
        val thisWeek = consistency(
            allSessions = sessions,
            sessionsInRange = sessions.filter { LocalDays.epochDay(it.completedAtMillis, tz) in week },
            matches = matches,
            activityMillis = activity,
            todayEpochDay = today,
            tz = tz,
            goalDays = goalDays,
            planSessions = planSessions
        )
        return WeekGlance(
            sessions = thisWeek.sessionsThisWeek,
            reps = thisWeek.totalReps,
            matches = thisWeek.matchesThisWeek,
            streakDays = thisWeek.currentStreakDays,
            weeklyGoal = thisWeek.weeklyGoal,
            headline = headline(sessions, today, tz),
            hasHistory = activity.isNotEmpty()
        )
    }

    /** Monday epoch days of the weeks shown for [range], oldest first, ending with the current week. */
    fun weeksFor(range: ProgressRange, todayEpochDay: Long, earliestEpochDay: Long?): List<Long> {
        val current = LocalDays.mondayOf(todayEpochDay)
        val first = when (val count = range.weeks) {
            null -> LocalDays.mondayOf(earliestEpochDay ?: todayEpochDay).coerceAtMost(current)
            else -> current - 7L * (count - 1)
        }
        return (first..current step 7L).toList()
    }

    /** UTC time from which the screen must load rows: the range start, or the headline's 8 weeks if earlier. */
    fun loadFromMillis(range: ProgressRange, nowMillis: Long, tz: UtcOffsetAt): Long {
        val weeks = range.weeks ?: return 0L
        val current = LocalDays.mondayOf(LocalDays.epochDay(nowMillis, tz))
        val firstWeek = current - 7L * (maxOf(weeks, HEADLINE_WEEKS * 2) - 1)
        // A day earlier than needed, so an unusual offset can't clip the first morning; filtered exactly later.
        return LocalDays.startOfDayUtc(firstWeek - 1, tz)
    }

    /** A session counts for speed only when the sensor ran and a real average was measured. */
    fun qualifiesForSpeed(session: TrainingSessionDetail): Boolean =
        session.sensorActive == true && (session.averageSpeedMs ?: 0f) > 0f

    private fun movesPerMinute(session: TrainingSessionDetail): Float? =
        session.movesPerMinute?.takeIf { it > 0f && session.sensorActive == true }

    /** A trend for each set of corners: a different mix of corners isn't progress (see [LikeForLike]). */
    fun speedTrends(sessions: List<TrainingSessionDetail>, weeks: List<Long>, tz: UtcOffsetAt): List<SpeedTrend> =
        sessions.filter(::qualifiesForSpeed).groupBy(LikeForLike::corners)
            .mapNotNull { (corners, drills) -> corners?.let { SpeedTrend(it, speedTrend(drills, weeks, tz)) } }
            .sortedWith(
                compareByDescending<SpeedTrend> { trend -> trend.weeks.count { it.averageMs != null } }
                    .thenByDescending { trend -> trend.weeks.sumOf { it.sessions } }
                    .thenByDescending { it.corners.size }
            )

    fun speedTrend(sessions: List<TrainingSessionDetail>, weeks: List<Long>, tz: UtcOffsetAt): List<SpeedWeek> {
        val byWeek = sessions.filter(::qualifiesForSpeed)
            .groupBy { LocalDays.mondayOf(LocalDays.epochDay(it.completedAtMillis, tz)) }
        return weeks.map { week ->
            val list = byWeek[week].orEmpty()
            SpeedWeek(
                weekStartDay = week,
                label = LocalDays.dayMonth(week),
                averageMs = list.takeIf { it.isNotEmpty() }?.map { it.averageSpeedMs!! }?.average()?.toFloat(),
                topMs = list.mapNotNull { it.topSpeedMs?.takeIf { top -> top > 0f } }.maxOrNull(),
                sessions = list.size
            )
        }
    }

    fun rateTrend(sessions: List<TrainingSessionDetail>, weeks: List<Long>, tz: UtcOffsetAt): List<RateWeek> {
        val byWeek = sessions.filter { movesPerMinute(it) != null }
            .groupBy { LocalDays.mondayOf(LocalDays.epochDay(it.completedAtMillis, tz)) }
        return weeks.map { week ->
            val list = byWeek[week].orEmpty()
            RateWeek(
                weekStartDay = week,
                label = LocalDays.dayMonth(week),
                movesPerMinute = list.takeIf { it.isNotEmpty() }?.map { movesPerMinute(it)!! }?.average()?.toFloat(),
                sessions = list.size
            )
        }
    }

    fun reactionTrend(sessions: List<TrainingSessionDetail>, weeks: List<Long>, tz: UtcOffsetAt): List<ReactionWeek> {
        val byWeek = sessions.mapNotNull { session -> session.reactions?.medianMs?.let { session.completedAtMillis to it } }
            .groupBy({ LocalDays.mondayOf(LocalDays.epochDay(it.first, tz)) }, { it.second })
        return weeks.map { week ->
            val medians = byWeek[week].orEmpty()
            ReactionWeek(week, LocalDays.dayMonth(week), medians.takeIf { it.isNotEmpty() }?.average()?.toFloat(), medians.size)
        }
    }

    /**
     * Per-corner average speed (weighted by measured moves) and median reaction time over [sessions].
     * Only speeds are compared, and each only with the corner opposite: a move to a middle corner is shorter
     * than one to the back, so it would nearly always come out slowest. A pair is compared once both corners
     * have [MIN_CORNER_MOVES] moves over [MIN_CORNER_SESSIONS] sessions. The weakest corner is the one
     * furthest behind its opposite, by [MIN_CORNER_GAP] or more.
     */
    fun cornerComparison(sessions: List<TrainingSessionDetail>): CornerComparison {
        val reactions = ReactionStats.byCorner(sessions.mapNotNull { it.reactions?.perCorner })
        val stats = CourtDirection.entries.map { direction ->
            val rows = sessions.mapNotNull { session ->
                session.perDirection.firstOrNull { it.direction == direction && it.moves > 0 && it.averageMs > 0f }
            }
            val moves = rows.sumOf { it.moves }
            CornerStat(
                direction = direction,
                averageMs = if (moves == 0) null else (rows.sumOf { it.averageMs.toDouble() * it.moves } / moves).toFloat(),
                moves = moves,
                sessions = rows.size,
                reaction = reactions[direction]
            )
        }
        fun hasEnough(stat: CornerStat) = stat.moves >= MIN_CORNER_MOVES && stat.sessions >= MIN_CORNER_SESSIONS
        val gaps = stats.groupBy { it.direction.row }.values.filter { pair -> pair.all(::hasEnough) }
            .map { pair ->
                val slower = pair.minBy { it.averageMs!! }
                slower.direction to 1f - slower.averageMs!! / pair.maxOf { it.averageMs!! }
            }
        if (gaps.isEmpty()) return CornerComparison(stats, CornerVerdict.NOT_ENOUGH_DATA, null)
        val widest = gaps.maxOf { it.second }
        if (widest < MIN_CORNER_GAP) return CornerComparison(stats, CornerVerdict.ALL_EQUAL, null)
        val slowest = gaps.filter { widest - it.second < TIE_EPSILON }.map { it.first }
        return if (slowest.size > 1) CornerComparison(stats, CornerVerdict.TIED, null, slowest, widest)
        else CornerComparison(stats, CornerVerdict.WEAKEST, slowest.single(), gap = widest)
    }

    fun consistency(
        allSessions: List<TrainingSessionDetail>,
        sessionsInRange: List<TrainingSessionDetail>,
        matches: List<SavedMatch>,
        activityMillis: List<Long>,
        todayEpochDay: Long,
        tz: UtcOffsetAt,
        goalDays: Int = WeeklyGoal.DEFAULT_DAYS,
        planSessions: List<PlanSessionLog> = emptyList()
    ): Consistency {
        val thisWeek = LocalDays.mondayOf(todayEpochDay)..todayEpochDay
        val days = activityMillis.map { LocalDays.epochDay(it, tz) }.filter { it <= todayEpochDay }.toSet()
        fun workouts(drills: List<TrainingSessionDetail>) = PlanWorkouts.count(drills.map { it.completedAtMillis }, planSessions)
        return Consistency(
            sessionsThisWeek = workouts(allSessions.filter { LocalDays.epochDay(it.completedAtMillis, tz) in thisWeek }),
            matchesThisWeek = matches.count { LocalDays.epochDay(it.updatedAtMillis, tz) in thisWeek },
            currentStreakDays = currentStreak(days, todayEpochDay),
            longestStreakDays = longestStreak(days),
            totalSessions = workouts(sessionsInRange),
            totalReps = sessionsInRange.sumOf { it.totalReps.coerceAtLeast(0) },
            activeMinutes = sessionsInRange.sumOf { (it.activeSeconds ?: 0L).coerceAtLeast(0L) } / 60L,
            weeklyGoal = WeeklyGoal.of(days, goalDays, todayEpochDay)
        )
    }

    /**
     * Consecutive active days ending today. If nothing has happened yet today, a streak that ran
     * through yesterday still counts (it isn't broken until a whole day is missed).
     */
    fun currentStreak(activeDays: Set<Long>, todayEpochDay: Long): Int {
        var day = when {
            todayEpochDay in activeDays -> todayEpochDay
            (todayEpochDay - 1) in activeDays -> todayEpochDay - 1
            else -> return 0
        }
        var count = 0
        while (day in activeDays) { count++; day-- }
        return count
    }

    fun longestStreak(activeDays: Collection<Long>): Int {
        var best = 0
        var run = 0
        var previous: Long? = null
        activeDays.distinct().sorted().forEach { day ->
            run = if (day - 1 == previous) run + 1 else 1
            best = maxOf(best, run)
            previous = day
        }
        return best
    }

    /**
     * The player's side, found by matching the player name in Settings against the names typed for each
     * side (ignoring case and spacing; default labels never match). Null when the name is blank, on
     * neither side, or on both.
     */
    fun playerSide(match: SavedMatch, playerName: String): Side? {
        val me = HeadToHead.normalize(playerName)
        if (me.isEmpty()) return null
        val slots = if (match.config.matchType == MatchType.SINGLES) listOf(0) else listOf(0, 1)
        fun onSide(side: Side) = slots.any { slot ->
            HeadToHead.normalize(match.names.entries[(if (side == Side.A) 0 else 2) + slot]) == me
        }
        val a = onSide(Side.A)
        val b = onSide(Side.B)
        return when {
            a && !b -> Side.A
            b && !a -> Side.B
            else -> null
        }
    }

    fun matchTrends(matches: List<SavedMatch>, playerName: String, tz: UtcOffsetAt): MatchTrends {
        val decided = matches.filter { it.completed && it.winner != null }
        val mine = decided.mapNotNull { match -> playerSide(match, playerName)?.let { match to it } }
        val monthly = mine
            .groupBy { (match, _) -> LocalDays.civil(LocalDays.epochDay(match.updatedAtMillis, tz)).let { it.year to it.month } }
            .toList()
            .sortedWith(compareBy({ it.first.first }, { it.first.second }))
            .map { (key, list) ->
                val wins = list.count { (match, side) -> match.winner == side }
                MonthlyWinRate(key.first, key.second, LocalDays.monthYear(key.first, key.second), wins, list.size - wins)
            }
        val sideById = mine.associate { (match, side) -> match.id to (match to side) }
        val opponents = HeadToHead.summarize(mine.map { it.first }).mapNotNull { record ->
            val (match, side) = sideById[record.matchIds.first()] ?: return@mapNotNull null
            // summarize() orients each pairing X/Y by the alphabetically first side key.
            val playerIsX = HeadToHead.sideKey(match, side) <= HeadToHead.sideKey(match, side.other)
            OpponentRecord(
                opponent = if (playerIsX) record.nameY else record.nameX,
                wins = if (playerIsX) record.matchesWonX else record.matchesWonY,
                losses = if (playerIsX) record.matchesWonY else record.matchesWonX
            )
        }
            .filter { it.played >= MIN_OPPONENT_MATCHES }
            .sortedWith(compareByDescending<OpponentRecord> { it.played }.thenBy { it.opponent.lowercase() })
        return MatchTrends(monthly, opponents, countedMatches = mine.size, unidentifiedMatches = decided.size - mine.size)
    }

    /**
     * Average speed over the last 4 weeks (this week and the 3 before) compared with the 4 weeks before that,
     * over the corners trained in both. Null unless both periods have [MIN_HEADLINE_SESSIONS] sessions with a
     * measured speed, and a corner in common.
     */
    fun headline(sessions: List<TrainingSessionDetail>, todayEpochDay: Long, tz: UtcOffsetAt): Headline? {
        val recentStart = LocalDays.mondayOf(todayEpochDay) - 7L * (HEADLINE_WEEKS - 1)
        val previousStart = recentStart - 7L * HEADLINE_WEEKS
        val qualifying = sessions.filter(::qualifiesForSpeed).map { LocalDays.epochDay(it.completedAtMillis, tz) to it }
        val recent = qualifying.filter { it.first in recentStart..todayEpochDay }.map { it.second }
        val previous = qualifying.filter { it.first in previousStart until recentStart }.map { it.second }
        if (recent.size < MIN_HEADLINE_SESSIONS || previous.size < MIN_HEADLINE_SESSIONS) return null
        val (previousAverage, recentAverage) = LikeForLike.change(previous, recent) ?: return null
        val deltaTenths = ((recentAverage - previousAverage) * 10f).roundToInt()
        val suffix = "compared with the previous $HEADLINE_WEEKS weeks"
        val text = when {
            deltaTenths > 0 -> "Average speed up ${formatTenths(deltaTenths)} m/s $suffix"
            deltaTenths < 0 -> "Average speed down ${formatTenths(-deltaTenths)} m/s $suffix"
            else -> "Average speed steady at ${oneDecimal(recentAverage)} m/s $suffix"
        }
        return Headline(text, recentAverage, previousAverage, recent.size, previous.size)
    }

    fun oneDecimal(value: Float): String {
        val tenths = (abs(value) * 10f).roundToInt()
        return formatTenths(if (value < 0f) -tenths else tenths)
    }
}

/** Plain-language chart summaries (TalkBack) and empty-state messages. */
object ProgressText {
    private fun trend(title: String, unit: String, range: ProgressRange, points: List<Pair<String, Float>>): String {
        val prefix = "$title, ${range.phrase}"
        if (points.isEmpty()) return "$prefix: no data yet."
        if (points.size == 1) {
            val (week, value) = points.single()
            return "$prefix: only the week of $week so far, ${ProgressStats.oneDecimal(value)} $unit."
        }
        val first = ProgressStats.oneDecimal(points.first().second)
        val last = ProgressStats.oneDecimal(points.last().second)
        val change = when {
            last.toFloat() > first.toFloat() -> "rose from $first to $last $unit"
            last.toFloat() < first.toFloat() -> "fell from $first to $last $unit"
            else -> "stayed at $last $unit"
        }
        val best = points.maxBy { it.second }.first
        return "$prefix: $change; best week $best."
    }

    fun speedSummary(range: ProgressRange, weeks: List<SpeedWeek>, corners: String? = null): String {
        val main = trend("Average speed" + corners?.let { " (${it.lowercase()})" }.orEmpty(), "m/s", range, weeks.mapNotNull { w -> w.averageMs?.let { w.label to it } })
        val top = weeks.filter { it.topMs != null }.maxByOrNull { it.topMs!! } ?: return main
        return "$main Top speed peaked at ${ProgressStats.oneDecimal(top.topMs!!)} m/s in the week of ${top.label}."
    }

    fun rateSummary(range: ProgressRange, weeks: List<RateWeek>): String =
        trend("Moves per minute", "moves/min", range, weeks.mapNotNull { w -> w.movesPerMinute?.let { w.label to it } })

    fun reactionSummary(range: ProgressRange, weeks: List<ReactionWeek>): String {
        val points = weeks.mapNotNull { week -> week.medianMs?.let { week.label to it.roundToInt() } }
        val prefix = "Reaction time, ${range.phrase}"
        if (points.isEmpty()) return "$prefix: no data yet."
        val (first, last) = points.first() to points.last()
        val change = when {
            points.size == 1 -> return "$prefix: only the week of ${first.first} so far, ${first.second} ms."
            last.second < first.second -> "improved from ${first.second} to ${last.second} ms"
            last.second > first.second -> "slowed from ${first.second} to ${last.second} ms"
            else -> "stayed at ${last.second} ms"
        }
        return "$prefix: $change; best week ${points.minBy { it.second }.first}. Lower is quicker."
    }

    fun cornerSummary(range: ProgressRange, comparison: CornerComparison, naming: CornerNaming = CornerNaming()): String {
        val measured = comparison.corners.filter { it.averageMs != null }
        val prefix = "Average speed by corner, ${range.phrase}"
        if (measured.isEmpty()) return "$prefix: no corner speeds yet."
        val values = measured.joinToString("; ") { "${naming.name(it.direction)} ${ProgressStats.oneDecimal(it.averageMs!!)} m/s" }
        val verdict = when (comparison.verdict) {
            CornerVerdict.WEAKEST -> " Weakest corner: ${naming.name(comparison.weakest!!)}, ${percent(comparison.gap)} slower than the one opposite."
            CornerVerdict.TIED -> " Weakest corners tied: ${comparison.tiedSlowest.joinToString(" and ") { naming.name(it) }}."
            CornerVerdict.ALL_EQUAL -> " Left and right are about equal."
            CornerVerdict.NOT_ENOUGH_DATA -> " Not enough data yet to pick a weakest corner."
        }
        return "$prefix: $values.$verdict"
    }

    fun winRateSummary(range: ProgressRange, months: List<MonthlyWinRate>): String {
        if (months.isEmpty()) return "Win rate by month, ${range.phrase}: no matches with your name yet."
        return "Win rate by month, ${range.phrase}: " + months.joinToString("; ") {
            "${it.label} ${percent(it.winRate)} (${it.wins} won, ${it.losses} lost)"
        } + "."
    }

    fun percent(rate: Float): String = "${(rate * 100f).roundToInt()}%"

    /** Shown instead of a trend chart with fewer than [ProgressStats.MIN_CHART_POINTS] weeks of data. */
    fun emptyTrend(weeksWithData: Int, what: String): String = when (weeksWithData) {
        0 -> "Do drills with the motion sensor on in 2 different weeks to see your $what."
        else -> "Do another drill with the motion sensor on next week to see your $what."
    }

    fun cornerHint(comparison: CornerComparison, naming: CornerNaming = CornerNaming()): String = when (comparison.verdict) {
        CornerVerdict.WEAKEST -> comparison.weakest!!.let {
            "Your weakest corner is ${naming.name(it)}: ${percent(comparison.gap)} slower than ${naming.name(it.opposite)}."
        }
        CornerVerdict.TIED -> "${comparison.tiedSlowest.joinToString(" and ") { naming.name(it) }} are your weakest corners, " +
            "each ${percent(comparison.gap)} slower than the one opposite."
        CornerVerdict.ALL_EQUAL -> "You're about as quick to the left as to the right."
        CornerVerdict.NOT_ENOUGH_DATA ->
            "Not enough data yet: a corner and the one opposite each need ${ProgressStats.MIN_CORNER_MOVES} measured moves " +
                "over ${ProgressStats.MIN_CORNER_SESSIONS} drills with the motion sensor on."
    }
}
