package com.example.badmintonbuddy

import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * The local UTC offset in force at a given instant. Taking the instant (rather than one fixed offset)
 * keeps sessions on the right local day and week across daylight-saving changes.
 */
fun interface UtcOffsetAt {
    fun offsetMillis(utcMillis: Long): Long

    companion object {
        fun fixed(offsetMillis: Long) = UtcOffsetAt { offsetMillis }

        /** The device's time zone, including its past and future clock changes. */
        val device: UtcOffsetAt = UtcOffsetAt { localUtcOffsetMillisAt(it) }
    }
}

enum class ProgressRange(val label: String, val weeks: Int?, val phrase: String) {
    LAST_4_WEEKS("4 weeks", 4, "last 4 weeks"),
    LAST_12_WEEKS("12 weeks", 12, "last 12 weeks"),
    ALL_TIME("All time", null, "all time");

    companion object {
        val DEFAULT = LAST_12_WEEKS
        fun fromName(name: String?): ProgressRange = entries.firstOrNull { it.name == name } ?: DEFAULT
    }
}

data class CivilDate(val year: Int, val month: Int, val day: Int)

/** Local calendar maths on epoch days (days since 1970-01-01 in local time). */
object LocalDays {
    const val DAY_MILLIS = 86_400_000L
    private val MONTHS = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")

    fun epochDay(utcMillis: Long, tz: UtcOffsetAt): Long =
        (utcMillis + tz.offsetMillis(utcMillis)).floorDiv(DAY_MILLIS)

    /** The Monday of [epochDay]'s week (1970-01-01 was a Thursday). */
    fun mondayOf(epochDay: Long): Long = epochDay - (epochDay + 3).mod(7L)

    /** UTC instant of local midnight starting [epochDay]. */
    fun startOfDayUtc(epochDay: Long, tz: UtcOffsetAt): Long {
        val local = epochDay * DAY_MILLIS
        return local - tz.offsetMillis(local - tz.offsetMillis(local))
    }

    /** Proleptic Gregorian date for an epoch day (H. Hinnant's civil_from_days). */
    fun civil(epochDay: Long): CivilDate {
        val z = epochDay + 719_468
        val era = z.floorDiv(146_097L)
        val doe = z - era * 146_097
        val yoe = (doe - doe / 1_460 + doe / 36_524 - doe / 146_096) / 365
        val doy = doe - (365 * yoe + yoe / 4 - yoe / 100)
        val mp = (5 * doy + 2) / 153
        val day = (doy - (153 * mp + 2) / 5 + 1).toInt()
        val month = (if (mp < 10) mp + 3 else mp - 9).toInt()
        val year = (yoe + era * 400 + if (month <= 2) 1 else 0).toInt()
        return CivilDate(year, month, day)
    }

    /** "3 Nov". */
    fun dayMonth(epochDay: Long): String = civil(epochDay).let { "${it.day} ${MONTHS[it.month - 1]}" }

    fun monthYear(year: Int, month: Int): String = "${MONTHS[month - 1]} $year"
}

data class SpeedWeek(
    val weekStartDay: Long,
    val label: String,
    /** Mean of the week's session averages; null = no qualifying session (a gap, not zero). */
    val averageMs: Float?,
    val topMs: Float?,
    val sessions: Int
)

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
    /** Null without a valid reaction to this corner. */
    val reaction: CornerReactionTotal? = null
)

/** What the weakest corner was picked by. */
enum class CornerBasis { SPEED, REACTION }

enum class CornerVerdict { NOT_ENOUGH_DATA, WEAKEST, TIED, ALL_EQUAL }

data class CornerComparison(
    /** All six corners in court order; [CornerStat.averageMs] is null when a corner has no measurements. */
    val corners: List<CornerStat>,
    val verdict: CornerVerdict,
    /** Set only when [verdict] is [CornerVerdict.WEAKEST]. */
    val weakest: CourtDirection?,
    /** The corners sharing the slowest average when [verdict] is [CornerVerdict.TIED]. */
    val tiedSlowest: List<CourtDirection> = emptyList(),
    val basis: CornerBasis = CornerBasis.SPEED
)

data class Consistency(
    val drillsThisWeek: Int,
    val matchesThisWeek: Int,
    val currentStreakDays: Int,
    val longestStreakDays: Int,
    val totalSessions: Int,
    val totalReps: Int,
    val activeMinutes: Long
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

data class ProgressReport(
    val range: ProgressRange,
    val todayEpochDay: Long,
    val speed: List<SpeedWeek>,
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
    /** Weakest corner: every compared corner needs this many measured moves… */
    const val MIN_CORNER_MOVES = 5
    /** …spread over at least this many sessions. */
    const val MIN_CORNER_SESSIONS = 3
    /** Headline: both 4-week periods need this many sessions with a measured speed. */
    const val MIN_HEADLINE_SESSIONS = 3
    const val HEADLINE_WEEKS = 4
    /** Per-opponent records are shown from this many finished, decided matches. */
    const val MIN_OPPONENT_MATCHES = 3
    /** A trend chart needs this many weeks with data; fewer shows an empty state. */
    const val MIN_CHART_POINTS = 2
    /** Corner averages closer than this are treated as equal (stored speeds have 0.1 m/s resolution). */
    private const val TIE_EPSILON_MS = 0.001f

    fun report(
        sessions: List<TrainingSessionDetail>,
        matches: List<SavedMatch>,
        range: ProgressRange,
        nowMillis: Long,
        tz: UtcOffsetAt,
        playerName: String,
        /** Every drill/match time used for streaks; defaults to the given sessions and matches. */
        activityMillis: List<Long>? = null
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
            speed = speedTrend(inRange, weeks, tz),
            rate = rateTrend(inRange, weeks, tz),
            reaction = reactionTrend(inRange, weeks, tz),
            corners = cornerComparison(inRange),
            consistency = consistency(sessions, inRange, matches, activity, today, tz),
            matches = matchTrends(matchesInRange, playerName, tz),
            headline = headline(sessions, today, tz)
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
     * Corners with no measurements aren't compared. The weakest corner is the one with the slowest
     * reaction once every compared corner has enough reactions ([CornerReactionTotal.enough]). Until then
     * it is the one with the lowest speed, which needs [MIN_CORNER_MOVES] moves over
     * [MIN_CORNER_SESSIONS] sessions for every corner. Both need at least two compared corners.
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
        val trained = stats.filter { it.moves > 0 || it.reaction != null }
        if (trained.size >= 2 && trained.all { it.reaction?.enough == true }) {
            val longest = trained.maxOf { it.reaction!!.medianMs }
            return verdict(stats, trained.size, trained.filter { it.reaction!!.medianMs == longest }, CornerBasis.REACTION)
        }
        val compared = stats.filter { it.moves > 0 }
        val enough = compared.size >= 2 &&
            compared.all { it.moves >= MIN_CORNER_MOVES && it.sessions >= MIN_CORNER_SESSIONS }
        if (!enough) return CornerComparison(stats, CornerVerdict.NOT_ENOUGH_DATA, null)
        val slowestAverage = compared.minOf { it.averageMs!! }
        return verdict(stats, compared.size, compared.filter { it.averageMs!! - slowestAverage < TIE_EPSILON_MS }, CornerBasis.SPEED)
    }

    private fun verdict(stats: List<CornerStat>, compared: Int, slowest: List<CornerStat>, basis: CornerBasis): CornerComparison {
        val corners = slowest.map { it.direction }
        return when (corners.size) {
            compared -> CornerComparison(stats, CornerVerdict.ALL_EQUAL, null, basis = basis)
            1 -> CornerComparison(stats, CornerVerdict.WEAKEST, corners.single(), basis = basis)
            else -> CornerComparison(stats, CornerVerdict.TIED, null, corners, basis)
        }
    }

    fun consistency(
        allSessions: List<TrainingSessionDetail>,
        sessionsInRange: List<TrainingSessionDetail>,
        matches: List<SavedMatch>,
        activityMillis: List<Long>,
        todayEpochDay: Long,
        tz: UtcOffsetAt
    ): Consistency {
        val thisWeek = LocalDays.mondayOf(todayEpochDay)..todayEpochDay
        val days = activityMillis.map { LocalDays.epochDay(it, tz) }.filter { it <= todayEpochDay }.toSet()
        return Consistency(
            drillsThisWeek = allSessions.count { LocalDays.epochDay(it.completedAtMillis, tz) in thisWeek },
            matchesThisWeek = matches.count { LocalDays.epochDay(it.updatedAtMillis, tz) in thisWeek },
            currentStreakDays = currentStreak(days, todayEpochDay),
            longestStreakDays = longestStreak(days),
            totalSessions = sessionsInRange.size,
            totalReps = sessionsInRange.sumOf { it.totalReps.coerceAtLeast(0) },
            activeMinutes = sessionsInRange.sumOf { (it.activeSeconds ?: 0L).coerceAtLeast(0L) } / 60L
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
     * The player's side, found by matching the Profile player name against the names typed for each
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
     * Average speed over the last 4 weeks (this week and the 3 before) compared with the 4 weeks
     * before that. Null unless both periods have [MIN_HEADLINE_SESSIONS] sessions with a measured speed.
     */
    fun headline(sessions: List<TrainingSessionDetail>, todayEpochDay: Long, tz: UtcOffsetAt): Headline? {
        val recentStart = LocalDays.mondayOf(todayEpochDay) - 7L * (HEADLINE_WEEKS - 1)
        val previousStart = recentStart - 7L * HEADLINE_WEEKS
        val qualifying = sessions.filter(::qualifiesForSpeed)
            .map { LocalDays.epochDay(it.completedAtMillis, tz) to it.averageSpeedMs!! }
        val recent = qualifying.filter { it.first in recentStart..todayEpochDay }.map { it.second }
        val previous = qualifying.filter { it.first in previousStart until recentStart }.map { it.second }
        if (recent.size < MIN_HEADLINE_SESSIONS || previous.size < MIN_HEADLINE_SESSIONS) return null
        val recentAverage = recent.average().toFloat()
        val previousAverage = previous.average().toFloat()
        val deltaTenths = ((recentAverage - previousAverage) * 10f).roundToInt()
        val suffix = "compared with the previous $HEADLINE_WEEKS weeks"
        val text = when {
            deltaTenths > 0 -> "Average speed up ${tenths(deltaTenths)} m/s $suffix"
            deltaTenths < 0 -> "Average speed down ${tenths(-deltaTenths)} m/s $suffix"
            else -> "Average speed steady at ${oneDecimal(recentAverage)} m/s $suffix"
        }
        return Headline(text, recentAverage, previousAverage, recent.size, previous.size)
    }

    fun oneDecimal(value: Float): String {
        val t = (abs(value) * 10f).roundToInt()
        return (if (value < 0f && t != 0) "-" else "") + tenths(t)
    }

    private fun tenths(t: Int) = "${t / 10}.${t % 10}"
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

    fun speedSummary(range: ProgressRange, weeks: List<SpeedWeek>): String {
        val main = trend("Average speed", "m/s", range, weeks.mapNotNull { w -> w.averageMs?.let { w.label to it } })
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
        val byReaction = comparison.basis == CornerBasis.REACTION
        val prefix = "${if (byReaction) "Reaction time" else "Average speed"} by corner, ${range.phrase}"
        val measured = comparison.corners.mapNotNull { corner ->
            val value = if (byReaction) corner.reaction?.let { formatReaction(it.medianMs) }
            else corner.averageMs?.let { "${ProgressStats.oneDecimal(it)} m/s" }
            value?.let { "${naming.name(corner.direction)} $it" }
        }
        if (measured.isEmpty()) return "$prefix: no corner speeds yet."
        val values = measured.joinToString("; ")
        val verdict = when (comparison.verdict) {
            CornerVerdict.WEAKEST -> " Weakest corner: ${naming.name(comparison.weakest!!)}."
            CornerVerdict.TIED -> " Slowest corners tied: ${comparison.tiedSlowest.joinToString(" and ") { naming.name(it) }}."
            CornerVerdict.ALL_EQUAL -> " All corners are equal."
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
        CornerVerdict.WEAKEST -> "Your slowest corner is ${naming.name(comparison.weakest!!)}${basis(comparison)}."
        CornerVerdict.TIED ->
            "${comparison.tiedSlowest.joinToString(" and ") { naming.name(it) }} are tied as your slowest corners${basis(comparison)}."
        CornerVerdict.ALL_EQUAL -> "All your measured corners are equally quick${basis(comparison)}."
        CornerVerdict.NOT_ENOUGH_DATA ->
            "Not enough data yet: each corner you train needs ${ProgressStats.MIN_CORNER_MOVES} measured moves " +
                "over ${ProgressStats.MIN_CORNER_SESSIONS} drills with the motion sensor on."
    }

    private fun basis(comparison: CornerComparison) =
        if (comparison.basis == CornerBasis.REACTION) ", going by reaction time" else ""
}
