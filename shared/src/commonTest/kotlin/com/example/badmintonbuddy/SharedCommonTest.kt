package com.example.badmintonbuddy

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SharedCommonTest {
    @Test
    fun repGoalStopsExactlyAtConfiguredLimit() {
        val config = DrillConfig(goalMode = DrillGoalMode.REPS, targetReps = 12)
        assertFalse(DrillRules.repLimitReached(config, DrillSessionState(currentSetReps = 11)))
        assertTrue(DrillRules.repLimitReached(config, DrillSessionState(currentSetReps = 12)))
    }

    @Test
    fun timeAndContinuousGoalsIgnoreRepLimit() {
        val session = DrillSessionState(currentSetReps = 100)
        assertFalse(
            DrillRules.repLimitReached(
                DrillConfig(goalMode = DrillGoalMode.TIME, targetReps = 10),
                session
            )
        )
        assertFalse(
            DrillRules.repLimitReached(
                DrillConfig(goalMode = DrillGoalMode.CONTINUOUS, targetReps = 10),
                session
            )
        )
    }

    @Test
    fun setCompletionOnlyRestsWhenAnotherSetRemains() {
        val config = DrillConfig(totalSets = 3)
        assertTrue(DrillRules.hasMoreSets(config, DrillSessionState(currentSet = 2)))
        assertFalse(DrillRules.hasMoreSets(config, DrillSessionState(currentSet = 3)))
    }

    @Test
    fun beginningRestClearsActiveTargetWithoutAdvancingSet() {
        val before = DrillSessionState(
            isDrillActive = true,
            currentDirection = CourtDirection.FRONT_LEFT,
            isFakeActive = true,
            currentSet = 2,
            currentSetReps = 8
        )
        val after = DrillRules.beginRest(before, restSeconds = 15)
        assertTrue(after.isResting)
        assertEquals(15, after.restTimeRemaining)
        assertEquals(2, after.currentSet)
        assertEquals(8, after.currentSetReps)
        assertEquals(null, after.currentDirection)
        assertFalse(after.isFakeActive)
    }

    @Test
    fun advancingFromRestIncrementsSetAndResetsRepAndTimer() {
        val before = DrillSessionState(
            isDrillActive = true,
            isResting = true,
            currentSet = 1,
            currentSetReps = 12,
            timeRemainingSeconds = 0
        )
        val after = DrillRules.beginNextSet(
            before,
            DrillConfig(totalSets = 3, targetDurationSeconds = 90)
        )
        assertFalse(after.isResting)
        assertEquals(2, after.currentSet)
        assertEquals(0, after.currentSetReps)
        assertEquals(90, after.timeRemainingSeconds)
    }

    @Test
    fun movementVarianceIsClampedAndIntervalStaysWithinConfiguredBounds() {
        assertEquals(0.05f, DrillTiming.clampMovementVarianceSeconds(-1f))
        assertEquals(0.5f, DrillTiming.clampMovementVarianceSeconds(1f))

        val min = DrillTiming.movementIntervalMillis(1.2f, true, 1.5f, -10L)
        val max = DrillTiming.movementIntervalMillis(1.2f, true, 1.5f, 10_000L)
        assertEquals(1_200L, min)
        assertEquals(1_700L, max)
        assertTrue(max - min <= 500L)
    }

    @Test
    fun fakeCueVarianceIsClampedAndDurationStaysWithinBounds() {
        assertEquals(50L, DrillTiming.clampFakeVarianceMillis(0L))
        assertEquals(500L, DrillTiming.clampFakeVarianceMillis(900L))

        val min = DrillTiming.fakeCueDurationMillis(300L, true, 900L, -1L)
        val max = DrillTiming.fakeCueDurationMillis(300L, true, 900L, 5_000L)
        assertEquals(300L, min)
        assertEquals(800L, max)
        assertTrue(max - min <= 500L)
    }

    @Test
    fun youtubeTitleHtmlEntitiesAreDecoded() {
        assertEquals(
            "Doubles & High Serve for Singles",
            "Doubles &amp; High Serve for Singles".decodeHtmlEntities()
        )
    }

    @Test
    fun sessionDefaultsToSignedOutOnStartup() {
        LocalAuthRepository.signOut()
        assertEquals(null, LocalAuthRepository.currentUser.value)
    }

    @Test
    fun movementDetectorIgnoresStillPhoneAndDebouncesBursts() {
        val detector = MovementPulseDetector(thresholdMs2 = 2.5f, minIntervalMillis = 300L)
        var pulses = 0
        // Phone at rest: gravity only.
        for (t in 0L until 500L step 20L) if (detector.onSample(0f, 0f, 9.81f, t)) pulses++
        assertEquals(0, pulses)
        // One sharp push-off spanning several samples counts once.
        for (t in 500L until 560L step 20L) if (detector.onSample(0f, 0f, 15f, t)) pulses++
        assertEquals(1, pulses)
        // Settle, then a second burst after the debounce window counts again.
        for (t in 560L until 900L step 20L) detector.onSample(0f, 0f, 9.81f, t)
        if (detector.onSample(0f, 0f, 15f, 900L)) pulses++
        assertEquals(2, pulses)
    }
}
