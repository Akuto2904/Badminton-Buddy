package com.example.badmintonbuddy

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DrillTimingTest {
    @Test
    fun theTickLeadsTheCueByTheChosenTime() {
        assertEquals(DrillTiming.CueWait(1_750, 250), DrillTiming.splitStepWait(2_000, true, 250))
        assertEquals(DrillTiming.CueWait(1_600, 400), DrillTiming.splitStepWait(2_000, true, 400))
    }

    @Test
    fun leadIsClampedTo150To400() {
        assertEquals(150, DrillTiming.splitStepWait(2_000, true, 10).tickLeadMillis)
        assertEquals(400, DrillTiming.splitStepWait(2_000, true, 9_000).tickLeadMillis)
        assertEquals(250, DrillTiming.DEFAULT_SPLIT_STEP_LEAD_MILLIS)
    }

    @Test
    fun theTickNeverChangesThePace() {
        for (gap in 0L..3_000L step 7L) for (lead in listOf(150L, 250L, 400L)) for (on in listOf(true, false)) {
            assertEquals(gap, DrillTiming.splitStepWait(gap, on, lead).totalMillis, "gap $gap lead $lead on $on")
        }
    }

    @Test
    fun atThe350MsMinimumTheLeadShrinksToClearThePreviousCue() {
        val wait = DrillTiming.splitStepWait(DrillTiming.MIN_CUE_DELAY_MILLIS, true, 400)
        assertEquals(DrillTiming.CueWait(100, 250), wait)
        // Shorter leads fit unchanged.
        assertEquals(DrillTiming.CueWait(200, 150), DrillTiming.splitStepWait(350, true, 150))
    }

    @Test
    fun noTickWhenItWouldNotFitOrIsOff() {
        assertNull(DrillTiming.splitStepWait(249, true, 250).tickLeadMillis)
        assertNotNull(DrillTiming.splitStepWait(250, true, 250).tickLeadMillis)
        assertEquals(DrillTiming.CueWait(2_000, null), DrillTiming.splitStepWait(2_000, false, 250))
    }

    @Test
    fun delayAfterAFakeKeepsThe350MsMinimum() {
        assertEquals(600, DrillTiming.delayAfterCueMillis(600, null), "no fake: the interval as set")
        assertEquals(1_700, DrillTiming.delayAfterCueMillis(2_000, 300))
        assertEquals(350, DrillTiming.delayAfterCueMillis(600, 300))
        assertEquals(350, DrillTiming.delayAfterCueMillis(600, 1_000))
    }

    @Test
    fun getReadyWaitsForTheAnnouncement() {
        assertEquals(800, DrillTiming.getReadyMillis(0, 250), "beeps keep the old get-ready time")
        assertEquals(800, DrillTiming.getReadyMillis(400, 0))
        assertEquals(1_300, DrillTiming.getReadyMillis(900, 250))
    }

    @Test
    fun spokenFakesAreHeardInFullOnlyWhereThePaceLeavesRoom() {
        assertEquals(700, DrillTiming.spokenFakeMillis(300, 700, 700, 2_000), "stretched to the clip")
        assertEquals(900, DrillTiming.spokenFakeMillis(900, 700, 700, 2_000), "never shortened")
        assertEquals(350, DrillTiming.spokenFakeMillis(300, 700, 700, 1_200), "only as far as the true call allows")
        assertEquals(300, DrillTiming.spokenFakeMillis(300, 700, 700, 600))
        assertEquals(300, DrillTiming.spokenFakeMillis(300, 0, 0, 2_000), "beeps unchanged")
    }

    @Test
    fun callsLongerThanTheIntervalLess150MsAreFlagged() {
        assertTrue(DrillTiming.callFits(450, 600, null))
        assertFalse(DrillTiming.callFits(451, 600, null))
        assertTrue(DrillTiming.callFits(700, 1_200, 300))
        assertFalse(DrillTiming.callFits(700, 1_100, 300), "a fake uses up part of the interval")
        assertEquals(0.9f, DrillTiming.fastestPaceSeconds(701, null))
        assertEquals(1.2f, DrillTiming.fastestPaceSeconds(700, 300))
        assertTrue(DrillTiming.callFits(700, 1_200, 300), "the suggested pace fits")
    }

    @Test
    fun longestFakeIncludesItsVariance() {
        assertNull(DrillTiming.longestFakeMillis(DrillConfig()))
        assertEquals(300, DrillTiming.longestFakeMillis(DrillConfig(fakeCuesEnabled = true)))
        assertEquals(500, DrillTiming.longestFakeMillis(DrillConfig(fakeCuesEnabled = true, fakeVarianceEnabled = true, fakeVarianceMs = 200)))
    }
}
