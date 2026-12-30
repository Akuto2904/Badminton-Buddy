package com.example.badmintonbuddy

import kotlin.math.roundToLong

/**
 * Spreadsheet export of training and match history: `drills.csv`, `plan-sessions.csv` and `matches.csv`,
 * packed in one ZIP (one file picker instead of three). RFC 4180 quoting, CRLF line ends, a UTF-8 BOM so spreadsheet apps
 * read accented names correctly. Free-text cells that a spreadsheet would treat as a formula
 * (starting with `=`, `+`, `-`, `@`, tab or carriage return) are prefixed with `'`.
 * No passwords or videos are ever included.
 */
object HistoryCsv {
    const val DRILLS_FILE = "drills.csv"
    const val PLAN_SESSIONS_FILE = "plan-sessions.csv"
    const val MATCHES_FILE = "matches.csv"
    const val MIME_TYPE = "application/zip"
    private const val BOM = "﻿"

    val drillHeader = listOf(
        "Completed (local time)", "Goal mode", "Sets", "Reps", "Pace (s)", "Zones", "Active time (s)",
        "Target reps", "Target duration (s)", "Directions", "Fake cues", "Movement sensor",
        "Measured moves", "Average speed (m/s)", "Top speed (m/s)", "Average speed by direction (m/s)",
        "Reaction time (ms)", "Best reaction (ms)", "Valid reactions", "Early starts", "Missed reactions",
        "Reaction time by direction (ms)", "Fake cues shown", "Fake cues fooled",
        "Plan session finished (local time)"
    )

    /** Everything the plans adapt by, so the rules can be tuned on real sessions. */
    val planSessionHeader = listOf(
        "Finished (local time)", "Plan", "Plan started (local time)", "Week", "Session", "Session name", "Result",
        "Step (1 easiest to 4)", "Pace (s)", "Speed against usual (%)", "Judged calls", "How it felt",
        "Drills", "Reps", "Active time (s)", "Average speed (m/s)"
    )

    val matchHeader = listOf(
        "Started (local time)", "Last played (local time)", "Match type", "Side A player 1", "Side A player 2",
        "Side B player 1", "Side B player 2", "Points per game", "Best of", "Win by two",
        "Games won A", "Games won B", "Game scores", "Status"
    )

    /** Guards against formula injection, then quotes per RFC 4180 when needed. */
    fun cell(value: String): String {
        val safe = if (value.isNotEmpty() && value[0] in FORMULA_STARTS) "'$value" else value
        val needsQuotes = safe.any { it == '"' || it == ',' || it == '\n' || it == '\r' }
        return if (needsQuotes) "\"" + safe.replace("\"", "\"\"") + "\"" else safe
    }

    private val FORMULA_STARTS = setOf('=', '+', '-', '@', '\t', '\r')

    fun row(values: List<String>): String = values.joinToString(",", transform = ::cell) + "\r\n"

    /** [formatDateTime] gives an ISO local date-time such as "2026-11-30T18:05:00". */
    fun drillsCsv(drills: List<BackupDrill>, plans: List<BackupPlan> = emptyList(), formatDateTime: (Long) -> String): String = buildString {
        val planSessions = plans.flatMap { it.sessions }
            .flatMap { session -> drillTimes(session).map { it to session.finishedAtMillis } }.toMap()
        append(BOM)
        append(row(drillHeader))
        drills.sortedBy { it.completedAtMillis }.forEach { d ->
            val detailed = d.detailVersion > 0
            val directions = d.directionsCsv.split(',').filter(String::isNotBlank)
                .map { name -> CourtDirection.entries.firstOrNull { it.name == name }?.displayName ?: name }
            val perDirection = SessionMetrics.decodeDirectionSpeeds(d.directionSpeeds)
                .joinToString("; ") { "${it.direction.displayName} ${oneDecimal(it.averageMs.toDouble())}" }
            append(
                row(
                    listOf(
                        formatDateTime(d.completedAtMillis),
                        d.goalMode,
                        d.totalSets.toString(),
                        d.totalReps.toString(),
                        oneDecimal(d.paceSeconds),
                        d.zonesCount.toString(),
                        if (detailed) d.activeSeconds.toString() else "",
                        if (detailed) d.targetReps.toString() else "",
                        if (detailed) d.targetDurationSeconds.toString() else "",
                        directions.joinToString("; "),
                        if (detailed) yesNo(d.fakeCuesEnabled) else "",
                        if (detailed) yesNo(d.sensorActive) else "",
                        if (detailed) d.measuredMoves.toString() else "",
                        d.averageSpeedMs?.let(::oneDecimal).orEmpty(),
                        d.topSpeedMs?.let(::oneDecimal).orEmpty(),
                        perDirection,
                        d.reactionMedianMs?.toString().orEmpty(),
                        d.reactionBestMs?.toString().orEmpty(),
                        d.reactionValid?.toString().orEmpty(),
                        d.reactionAnticipated?.toString().orEmpty(),
                        d.reactionMissed?.toString().orEmpty(),
                        ReactionStats.decode(d.directionReactions).joinToString("; ") { "${it.direction.displayName} ${it.medianMs}" },
                        d.fakesShown?.toString().orEmpty(),
                        d.fakesFooled?.toString().orEmpty(),
                        planSessions[d.completedAtMillis]?.let(formatDateTime).orEmpty()
                    )
                )
            )
        }
    }

    /** A row for each session of a training plan. Its drills are found by the time they finished, as in the app. */
    fun planSessionsCsv(plans: List<BackupPlan>, drills: List<BackupDrill>, formatDateTime: (Long) -> String): String = buildString {
        val byTime = drills.associateBy { it.completedAtMillis }
        append(BOM)
        append(row(planSessionHeader))
        plans.flatMap { plan -> plan.sessions.map { plan to it } }.sortedBy { (_, session) -> session.finishedAtMillis }.forEach { (plan, s) ->
            val known = TrainingPlans.byId(plan.planId)
            val played = drillTimes(s).mapNotNull(byTime::get)
            val measured = played.filter { it.averageSpeedMs != null && it.measuredMoves > 0 }
            val average = measured.takeIf { it.isNotEmpty() }
                ?.let { list -> list.sumOf { it.averageSpeedMs!! * it.measuredMoves } / list.sumOf { it.measuredMoves } }
            append(
                row(
                    listOf(
                        formatDateTime(s.finishedAtMillis),
                        known?.title ?: plan.planId,
                        formatDateTime(plan.startedAtMillis),
                        (s.week + 1).toString(),
                        (s.session + 1).toString(),
                        known?.weeks?.getOrNull(s.week.toInt())?.sessions?.getOrNull(s.session.toInt())?.title.orEmpty(),
                        if (s.completed) "Completed" else "Ended early",
                        (s.step + 1).toString(),
                        oneDecimal(s.paceTenths / 10.0),
                        s.keepUp?.let { (it * 100).roundToLong().toString() }.orEmpty(),
                        s.judgedCalls.toString(),
                        SessionFeel.entries.firstOrNull { it.name == s.feel }?.label.orEmpty(),
                        played.size.toString(),
                        played.sumOf { it.totalReps }.toString(),
                        played.sumOf { it.activeSeconds }.toString(),
                        average?.let(::oneDecimal).orEmpty()
                    )
                )
            )
        }
    }

    private fun drillTimes(session: BackupPlanSession) = session.drillTimes.split(',').mapNotNull { it.toLongOrNull() }

    fun matchesCsv(matches: List<BackupMatch>, formatDateTime: (Long) -> String): String = buildString {
        append(BOM)
        append(row(matchHeader))
        matches.sortedBy { it.createdAtMillis }.forEach { m ->
            append(
                row(
                    listOf(
                        formatDateTime(m.createdAtMillis),
                        formatDateTime(m.updatedAtMillis),
                        if (m.matchType.equals("DOUBLES", ignoreCase = true)) "Doubles" else "Singles",
                        m.nameA1, m.nameA2, m.nameB1, m.nameB2,
                        m.targetPoints.toString(),
                        m.bestOf.toString(),
                        yesNo(m.winByTwo),
                        m.setsA.toString(),
                        m.setsB.toString(),
                        m.setScores.replace(";", ", "),
                        if (m.status == "COMPLETED") "Completed" else "In progress"
                    )
                )
            )
        }
    }

    /** The CSV files as one ZIP, written to [out]. */
    fun writeZip(out: BackupOutput, data: BackupData, formatDateTime: (Long) -> String) {
        val zip = ZipWriter(out)
        zip.putEntry(DRILLS_FILE, drillsCsv(data.drills, data.plans, formatDateTime).encodeToByteArray())
        zip.putEntry(PLAN_SESSIONS_FILE, planSessionsCsv(data.plans, data.drills, formatDateTime).encodeToByteArray())
        zip.putEntry(MATCHES_FILE, matchesCsv(data.matches, formatDateTime).encodeToByteArray())
        zip.finish()
        out.close()
    }

    private fun yesNo(value: Boolean) = if (value) "Yes" else "No"

    /** 2.345 → "2.3"; locale-independent so the decimal point is always '.'. */
    fun oneDecimal(value: Double): String {
        if (value.isNaN() || value.isInfinite()) return ""
        return formatTenths((value * 10).roundToLong())
    }

    /** ISO-8601 local date-time from calendar fields (the platform supplies the time zone). */
    fun isoDateTime(year: Int, month: Int, day: Int, hour: Int, minute: Int, second: Int): String =
        "${year.toString().padStart(4, '0')}-${pad(month)}-${pad(day)}T${pad(hour)}:${pad(minute)}:${pad(second)}"

    private fun pad(v: Int) = v.toString().padStart(2, '0')
}
