package com.example.badmintonbuddy

import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.health.connect.client.records.metadata.Metadata
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.example.badmintonbuddy.db.BadmintonDatabase
import java.time.Instant
import java.time.ZoneOffset
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout

/** The Health Connect record itself, and the play times the scoreboard reports for it. */
@OptIn(ExperimentalCoroutinesApi::class)
class HealthConnectHostTest {
    @BeforeTest fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())
    @AfterTest fun tearDown() = Dispatchers.resetMain()

    private val workout = HealthWorkout(
        clientRecordId = "drill-5000", clientRecordVersion = 5000, title = "Footwork drill",
        startMillis = 1000, startOffsetSeconds = 0, endMillis = 5000, endOffsetSeconds = 3600, timesEstimated = false
    )

    @Test
    fun aWorkoutBecomesABadmintonSession() {
        val record = workout.toExerciseSession()
        assertEquals(ExerciseSessionRecord.EXERCISE_TYPE_BADMINTON, record.exerciseType)
        assertEquals("Footwork drill", record.title)
        assertNull(record.notes)
        assertEquals(Instant.ofEpochMilli(1000), record.startTime)
        assertEquals(ZoneOffset.UTC, record.startZoneOffset)
        assertEquals(Instant.ofEpochMilli(5000), record.endTime)
        assertEquals(ZoneOffset.ofHours(1), record.endZoneOffset)
        assertEquals("drill-5000", record.metadata.clientRecordId)
        assertEquals(5000, record.metadata.clientRecordVersion)
        assertEquals(Metadata.RECORDING_METHOD_ACTIVELY_RECORDED, record.metadata.recordingMethod)
    }

    @Test
    fun anEstimatedTimeSaysSo() {
        val record = workout.copy(timesEstimated = true, clientRecordVersion = 0).toExerciseSession()
        assertEquals("Start time estimated", record.notes)
        assertEquals(Metadata.RECORDING_METHOD_UNKNOWN, record.metadata.recordingMethod)
    }

    @Test
    fun theOnlyPermissionIsWriteExercise() {
        assertEquals(
            setOf(androidx.health.connect.client.permission.HealthPermission.getWritePermission(ExerciseSessionRecord::class)),
            HEALTH_PERMISSIONS
        )
    }

    @Test
    fun deletingOneDrillRemovesOnlyThatDrillAndItsRecord() = runBlocking {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        BadmintonDatabase.Schema.create(driver)
        val repository = DrillHistoryRepository(driver)
        val written = mutableSetOf<String>()
        val sync = HealthSync(
            storage = object : HealthStateStorage {
                override fun read(): String? = null
                override fun write(value: String) = Unit
            },
            gateway = object : HealthGateway {
                override suspend fun canWrite() = true
                override suspend fun upsert(workouts: List<HealthWorkout>) { written += workouts.map { it.clientRecordId } }
                override suspend fun delete(clientRecordId: String) { written -= clientRecordId }
            },
            load = { HealthSource(repository.observeAllDrills().first().map(TrainingSessionDetail::from), emptyList()) },
            now = { 1_000L }
        )
        sync.setEnabled(true)
        listOf(500_000L, 900_000L).forEach {
            repository.logCompletedDrill("Rep Limit", totalSets = 1, totalReps = 20, paceSeconds = 2f, zonesCount = 6, completedAtMillis = it)
        }
        sync.sync()
        assertEquals(setOf("drill-500000", "drill-900000"), written)

        val older = repository.observeAllDrills().first().single { it.completedAtMillis == 500_000L }
        repository.deleteDrill(older.id)
        assertEquals(listOf(900_000L), repository.observeAllDrills().first().map { it.completedAtMillis })
        assertEquals(20L, repository.observeLifetimeReps().first())
        assertEquals(HealthSyncResult.Done(0, 1), sync.sync())
        assertEquals(setOf("drill-900000"), written)
        driver.close()
    }

    @Test
    fun theScoreboardReportsWhenTheMatchWasPlayedNotWhenItWasSaved() {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        BadmintonDatabase.Schema.create(driver)
        val repository = DrillHistoryRepository(driver).matches
        val played = mutableListOf<Pair<Long, PlaySpan>>()
        var clock = 0L
        val board = ScorekeepingViewModel(
            repositoryProvider = { repository },
            initialConfig = ScoreConfig(bestOf = 1, targetPoints = 3, winByTwo = false),
            clock = { clock },
            onPlayed = { id, sitting -> played += id to sitting }
        )
        fun waitForSaves(count: Int) = runBlocking { withTimeout(5_000) { while (played.size < count) delay(5) } }

        repeat(3) { clock = (it + 1) * MINUTE; board.addPoint(Side.A) }
        waitForSaves(1)
        assertEquals(PlaySpan(MINUTE, 3 * MINUTE), played.single().second)

        // Naming a player later saves the match again but isn't play, and taps after the end don't count.
        clock = 50 * MINUTE
        board.addPoint(Side.B)
        board.setName(0, "Sam")
        waitForSaves(2)
        assertEquals(played[0], played[1])

        // A set added the next day is a new sitting of the same record.
        board.continueMatch()
        val nextDay = LocalDays.DAY_MILLIS
        repeat(3) { clock = nextDay + it * MINUTE; board.addPoint(Side.B) }
        waitForSaves(3)
        assertEquals(played[0].first to PlaySpan(nextDay, nextDay + 2 * MINUTE), played[2])
        assertTrue(board.score.finished)
        driver.close()
    }
}
