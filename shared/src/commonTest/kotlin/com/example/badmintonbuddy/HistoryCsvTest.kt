package com.example.badmintonbuddy

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class HistoryCsvTest {
    private val iso: (Long) -> String = { HistoryCsv.isoDateTime(2026, 11, 30, 18, 5, (it % 60).toInt()) }

    @Test
    fun quotesCommasNewLinesAndQuotesPerRfc4180() {
        assertEquals("plain", HistoryCsv.cell("plain"))
        assertEquals("\"Smith, Ana\"", HistoryCsv.cell("Smith, Ana"))
        assertEquals("\"Ana \"\"The Wall\"\"\"", HistoryCsv.cell("Ana \"The Wall\""))
        assertEquals("\"line one\nline two\"", HistoryCsv.cell("line one\nline two"))
        assertEquals("\"a\r\nb\"", HistoryCsv.cell("a\r\nb"))
        assertEquals("", HistoryCsv.cell(""))
    }

    @Test
    fun formulaLikeCellsArePrefixed() {
        assertEquals("'=HYPERLINK(\"x\")".let { "\"" + it.replace("\"", "\"\"") + "\"" }, HistoryCsv.cell("=HYPERLINK(\"x\")"))
        assertEquals("'+44 7700", HistoryCsv.cell("+44 7700"))
        assertEquals("'-1", HistoryCsv.cell("-1"))
        assertEquals("'@SUM(A1)", HistoryCsv.cell("@SUM(A1)"))
        assertEquals("'\tTabbed", HistoryCsv.cell("\tTabbed"))
        assertEquals("\"'\rCR\"", HistoryCsv.cell("\rCR"))
        assertEquals("Ana=Ben", HistoryCsv.cell("Ana=Ben"), "only a leading character is dangerous")
    }

    @Test
    fun drillsCsvHasHeaderIsoDatesAndOneDecimalSpeeds() {
        val csv = HistoryCsv.drillsCsv(
            listOf(
                BackupDrill(
                    completedAtMillis = 7, goalMode = "Rep Limit", totalSets = 2, totalReps = 24, paceSeconds = 2.25,
                    zonesCount = 6, detailVersion = 1, activeSeconds = 95, targetReps = 12,
                    directionsCsv = "FRONT_LEFT,BACK_RIGHT", sensorActive = true, measuredMoves = 20,
                    averageSpeedMs = 2.345, topSpeedMs = 3.96, directionSpeeds = "FRONT_LEFT:10:23:39",
                    reactionMedianMs = 412, reactionBestMs = 300, reactionValid = 14, reactionAnticipated = 1,
                    reactionMissed = 2, directionReactions = "FRONT_LEFT:14:412", fakesShown = 12, fakesFooled = 3
                )
            ),
            formatDateTime = iso
        )
        val lines = csv.removePrefix("﻿").split("\r\n")
        assertTrue(csv.startsWith("﻿"), "BOM so spreadsheet apps read UTF-8")
        assertEquals(HistoryCsv.drillHeader.joinToString(","), lines[0])
        assertEquals(
            "2026-11-30T18:05:07,Rep Limit,2,24,2.3,6,95,12,0,Front-Left; Back-Right,No,Yes,20,2.3,4.0,Front-Left 2.3,412,300,14,1,2,Front-Left 412,12,3,",
            lines[1]
        )
        assertEquals("", lines.last(), "every row ends with CRLF")
    }

    @Test
    fun matchesCsvEscapesFreeTextNames() {
        val csv = HistoryCsv.matchesCsv(
            listOf(BackupMatch(1, 2, "DOUBLES", "=cmd|' /C calc'!A0", "Ana, Jr", "Ben", "Cara", 21, 3, true, 2, 1, "21-17;19-21;21-15", "COMPLETED")),
            iso
        )
        val lines = csv.removePrefix("﻿").split("\r\n")
        assertEquals(HistoryCsv.matchHeader.joinToString(","), lines[0])
        assertEquals(
            "2026-11-30T18:05:01,2026-11-30T18:05:02,Doubles,'=cmd|' /C calc'!A0,\"Ana, Jr\",Ben,Cara,21,3,Yes,2,1,\"21-17, 19-21, 21-15\",Completed",
            lines[1]
        )
    }

    @Test
    fun oneDecimalIsLocaleIndependent() {
        assertEquals("2.3", HistoryCsv.oneDecimal(2.34))
        assertEquals("2.4", HistoryCsv.oneDecimal(2.35))
        assertEquals("0.0", HistoryCsv.oneDecimal(0.0))
        assertEquals("10.0", HistoryCsv.oneDecimal(9.96))
    }

    @Test
    fun planSessionsCsvHasWhatThePlansAdaptBy() {
        fun drill(at: Long, reps: Long, moves: Long, speed: Double?) = BackupDrill(
            completedAtMillis = at, goalMode = "Rep Limit", totalSets = 3, totalReps = reps, paceSeconds = 2.2, zonesCount = 6,
            detailVersion = 1, activeSeconds = 90, sensorActive = true, measuredMoves = moves, averageSpeedMs = speed
        )
        val drills = listOf(drill(3, 48, 10, 2.0), drill(5, 48, 30, 3.0), drill(6, 20, 0, null))
        val plan = BackupPlan(
            id = "p", planId = "intermediate", startedAtMillis = 1,
            sessions = listOf(
                BackupPlanSession(8, week = 1, session = 0, completed = false, paceTenths = 21, drillTimes = "7"),
                BackupPlanSession(
                    5, week = 0, session = 1, completed = true, step = 1, paceTenths = 22, drillTimes = "3,5", keepUp = 0.957,
                    judgedCalls = 88, feel = "TOO_EASY"
                )
            )
        )
        val lines = HistoryCsv.planSessionsCsv(listOf(plan), drills, iso).removePrefix("﻿").split("\r\n")
        assertEquals(HistoryCsv.planSessionHeader.joinToString(","), lines[0])
        assertEquals(
            "2026-11-30T18:05:05,Intermediate footwork,2026-11-30T18:05:01,1,2,Round the court,Completed,2,2.2,96,88,Too easy,2,96,180,2.8",
            lines[1]
        )
        // Not measured, not answered, and its drill was deleted.
        assertEquals("2026-11-30T18:05:08,Intermediate footwork,2026-11-30T18:05:01,2,1,Front–back speed,Ended early,1,2.1,,0,,0,0,0,", lines[2])
        // Each drill says which session it belongs to.
        val sessions = HistoryCsv.drillsCsv(drills, listOf(plan), iso).split("\r\n").drop(1).dropLast(1).map { it.substringAfterLast(',') }
        assertEquals(listOf("2026-11-30T18:05:05", "2026-11-30T18:05:05", ""), sessions)
    }

    @Test
    fun zipHoldsEveryFile() {
        val out = ByteArrayBackupOutput()
        HistoryCsv.writeZip(out, BackupData(), iso)
        val text = out.toByteArray().decodeToString()
        assertTrue("drills.csv" in text && "plan-sessions.csv" in text && "matches.csv" in text)
    }
}
