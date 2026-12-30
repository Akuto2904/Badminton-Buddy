package com.example.badmintonbuddy

import com.example.badmintonbuddy.db.DrillHistory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TrainingSessionsTest {
    private fun row(
        detailVersion: Long = 1,
        activeSeconds: Long = 120,
        sensorActive: Long = 1,
        movementPulses: Long = 50,
        averageSpeedMs: Double? = 2.4,
        topSpeedMs: Double? = 3.1,
        directionSpeeds: String = "FRONT_LEFT:3:24:31;BACK_RIGHT:2:18:20",
        goalMode: String = DrillGoalMode.REPS.displayName,
        totalReps: Long = 40
    ) = DrillHistory(
        id = 7,
        completedAtMillis = 1_700_000_000_000,
        goalMode = goalMode,
        totalSets = 2,
        totalReps = totalReps,
        paceSeconds = 1.5,
        zonesCount = 2,
        detailVersion = detailVersion,
        activeSeconds = activeSeconds,
        targetReps = 20,
        targetDurationSeconds = 90,
        directionsCsv = "FRONT_LEFT,BACK_RIGHT",
        fakeCuesEnabled = 1,
        sensorActive = sensorActive,
        movementPulses = movementPulses,
        measuredMoves = 5,
        averageSpeedMs = averageSpeedMs,
        topSpeedMs = topSpeedMs,
        directionSpeeds = directionSpeeds,
        ownerEmail = "local",
        reactionMedianMs = null, reactionBestMs = null, reactionValid = null, reactionAnticipated = null,
        reactionMissed = null, directionReactions = null, fakesShown = null, fakesFooled = null
    )

    @Test
    fun movesPerMinuteHandlesEdgeCasesWithoutDividingByZero() {
        assertEquals(25f, SessionMetrics.movesPerMinute(50, 120, sensorActive = true))
        assertEquals(0f, SessionMetrics.movesPerMinute(0, 120, sensorActive = true), "no movement is a real 0")
        assertNull(SessionMetrics.movesPerMinute(10, 0, sensorActive = true), "zero duration")
        assertNull(SessionMetrics.movesPerMinute(3, 5, sensorActive = true), "too short to be meaningful")
        assertNull(SessionMetrics.movesPerMinute(50, 120, sensorActive = false), "no sensor")
        assertEquals(0f, SessionMetrics.movesPerMinute(-4, 60, sensorActive = true), "negative clamped")
    }

    @Test
    fun formatsRateAndDuration() {
        assertEquals("25.0 moves/min", SessionMetrics.formatRate(25f))
        assertEquals("12.4 moves/min", SessionMetrics.formatRate(12.36f))
        assertEquals("Not enough data", SessionMetrics.formatRate(null))
        assertEquals("2m 05s", SessionMetrics.formatDuration(125))
        assertEquals("0m 00s", SessionMetrics.formatDuration(-3))
        assertEquals("1h 1m", SessionMetrics.formatDuration(3_660))
    }

    @Test
    fun directionSpeedsRoundTripAndToleratesBadData() {
        val rows = listOf(
            DirectionSpeed(CourtDirection.FRONT_LEFT, 3, 2.4f, 3.1f),
            DirectionSpeed(CourtDirection.MIDDLE_RIGHT, 1, 1.0f, 1.0f)
        )
        assertEquals(rows, SessionMetrics.decodeDirectionSpeeds(SessionMetrics.encodeDirectionSpeeds(rows)))
        assertEquals(emptyList(), SessionMetrics.decodeDirectionSpeeds(""))
        val still = mapOf(CourtDirection.FRONT_LEFT to 2, CourtDirection.BACK_RIGHT to 5)
        val stored = SessionMetrics.encodeDirectionSpeeds(rows, still)
        assertEquals(rows, SessionMetrics.decodeDirectionSpeeds(stored))
        assertEquals(still, SessionMetrics.decodeStill(stored))
        assertEquals(emptyMap(), SessionMetrics.decodeStill("FRONT_LEFT:3:24:31;NOWHERE:still:2;BACK_LEFT:still:x;BACK_LEFT:still:0"))
        val partial = SessionMetrics.decodeDirectionSpeeds("NOWHERE:1:2:3;FRONT_LEFT:x:2:3;BACK_LEFT:2:15:20;junk")
        assertEquals(listOf(DirectionSpeed(CourtDirection.BACK_LEFT, 2, 1.5f, 2.0f)), partial)
    }

    @Test
    fun detailedRowMapsEveryField() {
        val detail = TrainingSessionDetail.from(row())
        assertTrue(detail.hasDetails)
        assertEquals(7L, detail.id)
        assertEquals(120L, detail.activeSeconds)
        assertEquals("20 reps per set", detail.goalDescription)
        assertEquals(listOf(CourtDirection.FRONT_LEFT, CourtDirection.BACK_RIGHT), detail.directions)
        assertEquals(true, detail.fakeCuesEnabled)
        assertEquals(50, detail.movementPulses)
        assertEquals(25f, detail.movesPerMinute)
        assertEquals(2.4f, detail.averageSpeedMs)
        assertEquals(2, detail.perDirection.size)
        assertEquals("1m 30s per set", TrainingSessionDetail.from(row(goalMode = DrillGoalMode.TIME.displayName)).goalDescription)
    }

    @Test
    fun aRowSaysWhetherTheDrillWasEndedEarly() {
        fun early(row: DrillHistory) = TrainingSessionDetail.from(row).endedEarly
        // Two sets of 20 reps, or of 90 seconds.
        assertFalse(early(row()))
        assertTrue(early(row(totalReps = 39)))
        assertFalse(early(row(goalMode = DrillGoalMode.TIME.displayName, activeSeconds = 180, totalReps = 3)))
        assertTrue(early(row(goalMode = DrillGoalMode.TIME.displayName, activeSeconds = 179)))
        assertFalse(early(row(goalMode = DrillGoalMode.CONTINUOUS.displayName, totalReps = 1, activeSeconds = 2)))
        assertFalse(early(row(detailVersion = 0, totalReps = 1)), "older rows don't know their goal")
    }

    @Test
    fun legacyRowShowsSummaryOnly() {
        val detail = TrainingSessionDetail.from(
            row(detailVersion = 0, activeSeconds = 0, sensorActive = 0, movementPulses = 0,
                averageSpeedMs = null, topSpeedMs = null, directionSpeeds = "")
        )
        assertFalse(detail.hasDetails)
        assertNull(detail.activeSeconds)
        assertNull(detail.goalDescription)
        assertNull(detail.fakeCuesEnabled)
        assertNull(detail.movesPerMinute)
        assertNull(detail.averageSpeedMs)
        assertEquals(40, detail.totalReps, "summary fields still available")
    }

    @Test
    fun noSensorSessionHasNoMovementFigures() {
        val detail = TrainingSessionDetail.from(row(sensorActive = 0, averageSpeedMs = null, topSpeedMs = null, directionSpeeds = ""))
        assertEquals(false, detail.sensorActive)
        assertNull(detail.movementPulses)
        assertNull(detail.movesPerMinute)
    }

    @Test
    fun zeroOrBelowThresholdStoredAverageShowsAsNoAverage() {
        listOf(0.0, 0.1, Double.NaN).forEach { stored ->
            val detail = TrainingSessionDetail.from(row(averageSpeedMs = stored, topSpeedMs = stored, directionSpeeds = ""))
            assertNull(detail.averageSpeedMs, "stored $stored")
            assertNull(detail.topSpeedMs, "stored $stored")
            assertFalse(RecentActivity.drillDetail(detail).contains("average"), "stored $stored")
        }
        assertEquals(0.3f, SessionMetrics.measuredSpeed(0.3))
        assertNull(SessionMetrics.measuredSpeed(null))
    }

    @Test
    fun zeroDirectionRowsAreDropped() {
        assertEquals(
            listOf(DirectionSpeed(CourtDirection.BACK_LEFT, 2, 1.5f, 2.0f)),
            SessionMetrics.decodeDirectionSpeeds("FRONT_LEFT:0:0:0;MIDDLE_LEFT:3:0:0;BACK_LEFT:2:15:20")
        )
    }

    @Test
    fun backFromSessionDetailReturnsToTrainingHistory() {
        assertEquals(TRAINING_HISTORY_DESTINATION, backDestinationFor(trainingSessionDestination(42)))
        assertNull(backDestinationFor(TRAINING_HISTORY_DESTINATION))
    }

    @Test
    fun everyDrilledDirectionHasFiguresEvenWithoutMovement() {
        val moved = DirectionSpeed(CourtDirection.MIDDLE_LEFT, 5, 2.4f, 3.1f)
        fun none(direction: CourtDirection) = DirectionSpeed(direction, 0, 0f, 0f)
        val drilled = setOf(CourtDirection.MIDDLE_RIGHT, CourtDirection.MIDDLE_LEFT)
        assertEquals(listOf(moved, none(CourtDirection.MIDDLE_RIGHT)), SessionMetrics.directionFigures(drilled, listOf(moved)))
        assertEquals(drilled.map(::none).sortedBy { it.direction }, SessionMetrics.directionFigures(drilled, emptyList()))

        val session = ProgressFixtures.session(0, perDirection = listOf(moved))
        val directions = drilled.toList()
        assertEquals(2, session.copy(directions = directions, sensorActive = true).directionFigures.size)
        assertEquals(listOf(moved), session.copy(directions = directions, sensorActive = false).directionFigures, "nothing was measured")
    }
}
