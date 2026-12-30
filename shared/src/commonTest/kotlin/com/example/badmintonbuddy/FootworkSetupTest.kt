package com.example.badmintonbuddy

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class FootworkSetupTest {
    private val naming = CornerNaming()

    // ---------- steppers ----------

    @Test
    fun steppingMovesToTheNextMultipleAndStaysInRange() {
        assertEquals(25, steppedValue(20, 5, 5..100, up = true))
        assertEquals(15, steppedValue(20, 5, 5..100, up = false))
        assertEquals(100, steppedValue(100, 5, 5..100, up = true))
        assertEquals(5, steppedValue(5, 5, 5..100, up = false))
    }

    @Test
    fun aValueBetweenStepsGoesToTheNearestOneInThatDirection() {
        // 22 reps can come from a shared drill.
        assertEquals(25, steppedValue(22, 5, 5..100, up = true))
        assertEquals(20, steppedValue(22, 5, 5..100, up = false))
    }

    // ---------- the court ----------

    @Test
    fun theSummaryNamesAQuickPickOrCountsTheCorners() {
        assertEquals("Tap at least one corner", cornerSummary(emptySet(), naming))
        assertEquals("All 6. Tap one to leave it out.", cornerSummary(CourtDirection.ALL, naming))
        assertEquals("4 corners", cornerSummary(CourtDirection.FOUR_CORNERS, naming))
        assertEquals("Left side only", cornerSummary(CourtDirection.LEFT_SIDE, naming))
        assertEquals("3 of 6", cornerSummary(CourtDirection.LEFT_SIDE + CourtDirection.FRONT_RIGHT - CourtDirection.BACK_LEFT, naming))
    }

    @Test
    fun sidesFollowTheCornerLabels() {
        val leftHanded = CornerNaming(CornerLabels.FOREHAND_BACKHAND, Handedness.LEFT)
        assertEquals("Forehand side only", cornerSummary(CourtDirection.LEFT_SIDE, leftHanded))
        assertEquals("Backhand side only", cornerSummary(CourtDirection.RIGHT_SIDE, leftHanded))
    }

    @Test
    fun aPatternNumbersEachCornerByItsSteps() {
        val steps = listOf(CourtDirection.FRONT_LEFT, CourtDirection.BACK_RIGHT, CourtDirection.FRONT_LEFT).map { PatternStep(it) }
        assertEquals("1, 3", patternOrder(steps, CourtDirection.FRONT_LEFT))
        assertEquals("2", patternOrder(steps, CourtDirection.BACK_RIGHT))
        assertEquals("", patternOrder(steps, CourtDirection.MIDDLE_LEFT))
    }

    // ---------- length ----------

    @Test
    fun theLengthIsEveryRepAndTheRestsBetweenSets() {
        assertEquals("About 40 seconds", drillLengthText(DrillConfig()))
        // 3 × 20 × 1.5 s, and two 15 s rests.
        assertEquals("About 2m 00s, with rests", drillLengthText(DrillConfig(totalSets = 3, intervalSeconds = 1.5f)))
        assertEquals("About 1m 30s", drillLengthText(DrillConfig(goalMode = DrillGoalMode.TIME, targetDurationSeconds = 90)))
        assertNull(drillLengthText(DrillConfig(goalMode = DrillGoalMode.CONTINUOUS, totalSets = 3)))
    }

    // ---------- calls ----------

    @Test
    fun theCallsRowSaysWhatIsOn() {
        val all = DrillCueSettings(cueStyle = CueStyle.NUMBERS, splitStepEnabled = true, callShots = true, groupMode = true)
        assertEquals("Numbers, 5 s countdown, split-step tick, shots, group mode", callsSummary(all, audioOn = true, spokenSupported = true))
        assertEquals("Silent, 5 s countdown, shots, group mode", callsSummary(all, audioOn = false, spokenSupported = true))
        val quick = DrillCueSettings(cueStyle = CueStyle.NUMBERS, countdownSeconds = 3)
        assertEquals("Beep, 3 s countdown", callsSummary(quick, audioOn = true, spokenSupported = false))
    }
}
