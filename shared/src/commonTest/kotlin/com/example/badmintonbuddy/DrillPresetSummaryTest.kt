package com.example.badmintonbuddy

import kotlin.test.Test
import kotlin.test.assertEquals

class DrillPresetSummaryTest {
    @Test
    fun intervalsRoundToOneDecimalInsteadOfTruncating() {
        assertEquals("0.8", formatIntervalSeconds((0.7f + 0.1f).toDouble())) // 0.79999995 as a float
        assertEquals("1.2", formatIntervalSeconds(1.2000000476837158))
        assertEquals("2.0", formatIntervalSeconds(2.0))
        assertEquals("10.0", formatIntervalSeconds(9.96))
        assertEquals("0.6", formatIntervalSeconds(0.6))
    }

    @Test
    fun summaryUsesPlainWordsForEachGoal() {
        assertEquals(
            "20 reps × 2 sets • 1.5 s between changes • 2 corners: Front-Left, Back-Right",
            drillPresetSummary("REPS", 20, 120, 2, 1.5, "FRONT_LEFT,BACK_RIGHT")
        )
        assertEquals(
            "2:00 × 1 set • 2.0 s between changes • All 6 corners",
            drillPresetSummary("TIME", 20, 120, 1, 2.0000000298, CourtDirection.entries.joinToString(",") { it.name })
        )
        assertEquals(
            "Endless • 0.8 s between changes • Front-Left",
            drillPresetSummary("CONTINUOUS", 20, 120, 1, 0.79999995, "FRONT_LEFT")
        )
    }

    @Test
    fun unknownStoredValuesAreSkippedNotShownRaw() {
        assertEquals(
            "3 sets • 2.0 s between changes • Front-Left",
            drillPresetSummary("SPRINT", 20, 120, 3, 2.0, "FRONT_LEFT, NOWHERE")
        )
        assertEquals("1 set • 2.0 s between changes • All 6 corners", drillPresetSummary("", 0, 0, 1, 2.0, ""))
    }
}
