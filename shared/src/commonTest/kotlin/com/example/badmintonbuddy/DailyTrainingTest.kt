package com.example.badmintonbuddy

import kotlin.test.Test
import kotlin.test.assertEquals

class DailyTrainingTest {
    @Test
    fun sameDayAlwaysGivesSameRecommendation() {
        (0L..50L).forEach { day ->
            assertEquals(DailyTraining.forEpochDay(day), DailyTraining.forEpochDay(day))
        }
    }

    @Test
    fun recommendationsRotateThroughAllThreeOptions() {
        val picks = (20_000L until 20_060L).map(DailyTraining::forEpochDay).toSet()
        assertEquals(DailyTraining.entries.toSet(), picks)
    }

    @Test
    fun localEpochDayUsesTimezoneOffset() {
        val justBeforeUtcMidnight = 86_400_000L * 20_000 - 1 // 23:59:59.999 UTC, day 19_999
        assertEquals(19_999L, DailyTraining.localEpochDay(justBeforeUtcMidnight, 0L))
        // One hour ahead of UTC (e.g. BST): already the next local day.
        assertEquals(20_000L, DailyTraining.localEpochDay(justBeforeUtcMidnight, 3_600_000L))
        // Behind UTC near the start of the day: still the previous local day.
        assertEquals(19_999L, DailyTraining.localEpochDay(86_400_000L * 20_000 + 1, -3_600_000L))
    }
}
