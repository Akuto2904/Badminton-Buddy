package com.example.badmintonbuddy

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.example.badmintonbuddy.db.BadmintonDatabase
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlin.math.roundToInt
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull

/** Reaction times against a real (in-memory) SQLite database. */
class ReactionTimeHostTest {
    private val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)

    @AfterTest
    fun close() = driver.close()

    private fun repository(): DrillHistoryRepository {
        BadmintonDatabase.Schema.create(driver)
        return DrillHistoryRepository(driver)
    }

    private val reactions = ReactionSummary(
        medianMs = 412, bestMs = 300, valid = 6, anticipated = 1, missed = 2,
        perCorner = listOf(CornerReaction(CourtDirection.FRONT_LEFT, 4, 400), CornerReaction(CourtDirection.BACK_RIGHT, 2, 450)),
        fakesShown = 12, fakesFooled = 3
    )

    private suspend fun DrillHistoryRepository.save(reactions: ReactionSummary?, at: Long) = logCompletedDrill(
        "Rep Limit", 1, 20, 2f, 6,
        SessionExtras(60, 20, 0, CourtDirection.ALL, true, true, 10, null, reactions), completedAtMillis = at
    )

    private suspend fun DrillHistoryRepository.sessions() = observeAllDrills().first().map(TrainingSessionDetail::from)

    @Test
    fun upgradingFromSchema11KeepsOldDrillsWithoutReactionTimes() = runBlocking {
        val repository = repository()
        // The DrillHistory table exactly as it was in schema 11.
        driver.execute(null, "DROP TABLE DrillHistory", 0)
        driver.execute(
            null,
            """
            CREATE TABLE DrillHistory (
                id INTEGER NOT NULL PRIMARY KEY AUTOINCREMENT, completedAtMillis INTEGER NOT NULL, goalMode TEXT NOT NULL,
                totalSets INTEGER NOT NULL, totalReps INTEGER NOT NULL, paceSeconds REAL NOT NULL, zonesCount INTEGER NOT NULL,
                detailVersion INTEGER NOT NULL DEFAULT 0, activeSeconds INTEGER NOT NULL DEFAULT 0,
                targetReps INTEGER NOT NULL DEFAULT 0, targetDurationSeconds INTEGER NOT NULL DEFAULT 0,
                directionsCsv TEXT NOT NULL DEFAULT '', fakeCuesEnabled INTEGER NOT NULL DEFAULT 0,
                sensorActive INTEGER NOT NULL DEFAULT 0, movementPulses INTEGER NOT NULL DEFAULT 0,
                measuredMoves INTEGER NOT NULL DEFAULT 0, averageSpeedMs REAL, topSpeedMs REAL,
                directionSpeeds TEXT NOT NULL DEFAULT '', ownerEmail TEXT NOT NULL DEFAULT ''
            )
            """.trimIndent(),
            0
        )
        driver.execute(
            null,
            "INSERT INTO DrillHistory (completedAtMillis, goalMode, totalSets, totalReps, paceSeconds, zonesCount, detailVersion, ownerEmail) " +
                "VALUES (5, 'Rep Limit', 1, 20, 2.0, 6, 1, 'local')",
            0
        )

        BadmintonDatabase.Schema.migrate(driver, 11, 12)

        assertEquals(12, BadmintonDatabase.Schema.version)
        val old = repository.observeAllDrills().first().single()
        assertEquals(20, old.totalReps)
        assertNull(old.reactionValid)
        assertNull(old.directionReactions)
        assertNull(old.fakesShown)
        assertNull(TrainingSessionDetail.from(old).reactions)
        repository.save(reactions, at = 9)
        assertEquals(listOf(reactions, null), repository.sessions().map { it.reactions }, "the migrated table matches the queries")
    }

    @Test
    fun smartModeReadsTheLatestDrillsWithSpeeds() = runBlocking {
        val repository = repository()
        suspend fun save(speed: MovementSpeedSummary?, at: Long) = repository.logCompletedDrill(
            "Rep Limit", 1, 20, 2f, 6, SessionExtras(60, 20, 0, CourtDirection.ALL, true, true, 10, speed, null), completedAtMillis = at
        )
        val still = mapOf(CourtDirection.MIDDLE_RIGHT to 2)
        for (at in 1..12) {
            val average = at / 10f + 1f
            save(MovementSpeedSummary(3, average, average, listOf(DirectionSpeed(CourtDirection.FRONT_LEFT, 3, average, average)), still), at.toLong())
        }
        save(null, 20)
        save(MovementSpeedSummary(0, 0f, 0f, emptyList(), still), 21)
        val recent = repository.recentCornerSpeeds(SmartWeights.SESSIONS)
        assertEquals((12 downTo 3).map { it + 10 }, recent.map { (it.getValue(CourtDirection.FRONT_LEFT).averageMs * 10).roundToInt() })
        assertEquals(CornerSpeed(2, 0.0), recent.first()[CourtDirection.MIDDLE_RIGHT], "a call without a move counts as slow")
    }

    @Test
    fun reactionTimesTravelInBackupsAndOlderSnapshotsStillImport() = runBlocking {
        val repository = repository()
        repository.save(reactions, 1)
        repository.save(null, 2)
        val data = repository.backupSnapshot()
        val snapshot = AutoBackupSnapshot(AutoBackupFormat.FORMAT_VERSION, BadmintonDatabase.Schema.version, counts = data.counts(0), data = data)
        val check = AutoBackupFormat.check(AutoBackupFormat.encode(snapshot), "{}", BadmintonDatabase.Schema.version)
        val contents = BackupContents(BackupManifest(), BackupSettings(), assertIs<SnapshotCheck.Valid>(check).snapshot.data, emptyList())
        repository.deleteAllData()
        repository.applyRestore(BackupMerge.plan(BackupData(), emptySet(), contents, RestoreMode.MERGE, false), requireEmpty = true)
        assertEquals(listOf(null, reactions), repository.sessions().map { it.reactions })

        val old = """{"formatVersion":4,"schemaVersion":11,"counts":{"drills":1},"data":{"drills":[{"completedAtMillis":5}]}}"""
        val oldCheck = AutoBackupFormat.check(old, "{}", BadmintonDatabase.Schema.version)
        assertNull(assertIs<SnapshotCheck.Valid>(oldCheck).snapshot.data.drills.single().reactionValid)
    }
}
