package com.example.badmintonbuddy

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

internal const val MINUTE = 60_000L
internal const val DONE = 1_800_000_000_000L

internal fun testDrill(completedAt: Long = DONE, sets: Int = 2, activeSeconds: Long? = 90, topSpeed: Float? = null) =
    TrainingSessionDetail(
        id = 1, completedAtMillis = completedAt, goalMode = "Rep Limit", totalSets = sets, totalReps = 40,
        paceSeconds = 2f, zonesCount = 6, hasDetails = activeSeconds != null, activeSeconds = activeSeconds,
        goalDescription = null, directions = CourtDirection.entries.toList(), fakeCuesEnabled = false,
        sensorActive = topSpeed != null, movementPulses = null, movesPerMinute = null, measuredMoves = 0,
        averageSpeedMs = topSpeed, topSpeedMs = topSpeed, perDirection = emptyList()
    )

internal fun testMatch(
    createdAt: Long = DONE, updatedAt: Long = createdAt, games: Int = 1, completed: Boolean = true
) = SavedMatch(
    id = 1, createdAtMillis = createdAt, updatedAtMillis = updatedAt, config = ScoreConfig.STANDARD_15,
    names = PlayerNames(listOf("Sam", "", "Priya", "")), sets = List(games) { FinishedSet(15, 10) }, completed = completed
)

class HealthWorkoutsTest {
    private val utc = UtcOffsetAt.fixed(0)

    @Test
    fun aDrillUsesItsObservedStartAndSavedEnd() {
        val observed = listOf(PlaySpan(1, 2), PlaySpan(DONE - 5 * MINUTE, DONE - 40))
        val workout = HealthWorkouts.fromDrill(testDrill(), observed, utc)
        assertEquals("drill-$DONE", workout.clientRecordId)
        assertEquals("Footwork drill", workout.title)
        assertEquals(DONE - 5 * MINUTE, workout.startMillis)
        assertEquals(DONE, workout.endMillis)
        assertFalse(workout.timesEstimated)
    }

    @Test
    fun aDrillWithoutAnObservedStartIsEstimatedFromActiveTimeAndRests() {
        val workout = HealthWorkouts.fromDrill(testDrill(sets = 3, activeSeconds = 90), emptyList(), utc)
        assertEquals(DONE - (90 + 2 * DrillRules.REST_SECONDS) * 1000L, workout.startMillis)
        assertTrue(workout.timesEstimated)
        // Saved before details existed: reps × pace.
        val legacy = HealthWorkouts.fromDrill(testDrill(sets = 1, activeSeconds = null), emptyList(), utc)
        assertEquals(DONE - 80_000L, legacy.startMillis)
    }

    @Test
    fun startAndEndEachUseTheirOwnZoneOffset() {
        // The clocks go forward while the drill runs.
        val change = DONE - MINUTE
        val tz = UtcOffsetAt { if (it < change) 0L else 60 * MINUTE }
        val workout = HealthWorkouts.fromDrill(testDrill(), listOf(PlaySpan(DONE - 5 * MINUTE, DONE)), tz)
        assertEquals(0, workout.startOffsetSeconds)
        assertEquals(3600, workout.endOffsetSeconds)
        val india = HealthWorkouts.fromDrill(testDrill(), emptyList(), UtcOffsetAt.fixed(330 * MINUTE))
        assertEquals(19_800, india.startOffsetSeconds)
    }

    @Test
    fun aWorkoutAlwaysEndsAfterItStarts() {
        val drill = HealthWorkouts.fromDrill(testDrill(sets = 1, activeSeconds = 0), emptyList(), utc)
        assertEquals(1000, drill.endMillis - drill.startMillis)
        val oneRally = HealthWorkouts.fromMatch(testMatch(), listOf(PlaySpan(DONE, DONE)), utc).single()
        assertEquals(1000, oneRally.endMillis - oneRally.startMillis)
    }

    @Test
    fun onlyFinishedMatchesAreMappedAndNeverWithNames() {
        assertEquals(emptyList(), HealthWorkouts.fromMatch(testMatch(completed = false), emptyList(), utc))
        val workout = HealthWorkouts.fromMatch(testMatch(), listOf(PlaySpan(DONE - 20 * MINUTE, DONE)), utc).single()
        assertEquals("match-$DONE", workout.clientRecordId)
        assertEquals("Badminton match", workout.title)
        assertEquals(DONE - 20 * MINUTE, workout.startMillis)
        assertEquals(DONE, workout.endMillis)
    }

    @Test
    fun oldMatchesGetAnEstimatedStart() {
        // Game 1 was saved at DONE; two more took 30 minutes, so game 1 is taken as 15.
        val three = HealthWorkouts.fromMatch(testMatch(updatedAt = DONE + 30 * MINUTE, games = 3), emptyList(), utc).single()
        assertEquals(DONE - 15 * MINUTE, three.startMillis)
        assertEquals(DONE + 30 * MINUTE, three.endMillis)
        assertTrue(three.timesEstimated)
        // Continued two days later: never a two-day workout.
        val later = DONE + 48 * 60 * MINUTE
        val continued = HealthWorkouts.fromMatch(testMatch(updatedAt = later, games = 3), emptyList(), utc).single()
        assertEquals(later - 36 * MINUTE, continued.startMillis)
    }

    @Test
    fun aSetAddedMuchLaterIsItsOwnWorkout() {
        val first = PlaySpan(DONE, DONE + 20 * MINUTE)
        val soon = HealthWorkouts.addSpan(listOf(first), PlaySpan(DONE + 30 * MINUTE, DONE + 40 * MINUTE))
        assertEquals(listOf(PlaySpan(DONE, DONE + 40 * MINUTE)), soon)
        val nextDay = PlaySpan(DONE + 24 * 60 * MINUTE, DONE + 24 * 60 * MINUTE + 10 * MINUTE)
        val both = HealthWorkouts.addSpan(soon, nextDay)
        val workouts = HealthWorkouts.fromMatch(testMatch(games = 3), both, utc)
        assertEquals(listOf("match-$DONE", "match-$DONE-2"), workouts.map { it.clientRecordId })
        assertEquals(listOf("match-$DONE"), workouts.map { HealthWorkouts.sourceId(it.clientRecordId) }.distinct())
    }

    @Test
    fun aRecordedTimeOutranksAnEstimate() {
        val estimated = HealthWorkouts.fromDrill(testDrill(), emptyList(), utc)
        val recorded = HealthWorkouts.fromDrill(testDrill(), listOf(PlaySpan(DONE - MINUTE, DONE)), utc)
        assertEquals(estimated.clientRecordId, recorded.clientRecordId)
        assertTrue(recorded.clientRecordVersion > estimated.clientRecordVersion)
    }
}
