package com.example.badmintonbuddy

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.example.badmintonbuddy.db.BadmintonDatabase
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/** Drill patterns against a real (in-memory) SQLite database. */
class DrillPatternHostTest {
    private val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)

    @AfterTest
    fun close() = driver.close()

    private fun repository(): DrillHistoryRepository {
        BadmintonDatabase.Schema.create(driver)
        return DrillHistoryRepository(driver)
    }

    private val steps = listOf(PatternStep(CourtDirection.BACK_LEFT, ShotType.SMASH), PatternStep(CourtDirection.FRONT_LEFT))

    @Test
    fun upgradingFromSchema10AddsTheTableAndKeepsEverything() = runBlocking {
        val repository = repository()
        // Schema 10 is today's schema without the pattern table.
        driver.execute(null, "DROP TABLE SavedDrillPattern", 0)
        repository.saveDrillPreset("Speed", QUICK_START_DRILL)
        repository.logCompletedDrill("Rep Limit", 1, 20, 2f, 6)

        BadmintonDatabase.Schema.migrate(driver, 10, 11)

        assertEquals(11, BadmintonDatabase.Schema.version)
        assertEquals("Speed", repository.observeDrillPresets().first().single().name)
        assertEquals(1, repository.observeAllDrills().first().size)
        assertTrue(repository.patterns.observeAll().first().isEmpty())
        val saved = repository.patterns.save(null, "Mine", "", steps)
        assertEquals(listOf(saved), repository.patterns.observeAll().first(), "the migrated table matches the queries")
    }

    @Test
    fun patternsAreSavedEditedAndDeleted() = runBlocking {
        val patterns = repository().patterns
        val saved = patterns.save(null, "  Smash\n drill ", "", steps)
        assertEquals("Smash  drill", saved.name)
        val edited = patterns.save(saved.id, "Smash drill", "Twice", steps + steps)
        assertEquals(saved.id, edited.id)
        assertEquals(listOf(edited), patterns.observeAll().first())
        assertFailsWith<IllegalArgumentException> { patterns.save(null, "smash DRILL", "", steps) }
        assertFailsWith<IllegalArgumentException> { patterns.save(null, "Diagonal X", "", steps) }
        assertFailsWith<IllegalArgumentException> { patterns.save(null, "Empty", "", emptyList()) }
        assertEquals(1, patterns.observeAll().first().size)
        patterns.delete(saved.id)
        assertTrue(patterns.observeAll().first().isEmpty())
    }

    @Test
    fun importsNeverOverwrite() = runBlocking {
        val repository = repository()
        val mine = repository.patterns.save(null, "Mine", "", steps)
        val imported = repository.patterns.import("Mine", "", steps.take(1))
        assertEquals("Mine (2)", imported.name)
        assertEquals("Diagonal X (2)", repository.patterns.import("Diagonal X", "", steps).name)
        assertTrue(mine in repository.patterns.observeAll().first())
        assertEquals("Speed", repository.importDrillPreset("Speed", QUICK_START_DRILL))
        assertEquals("Speed (2)", repository.importDrillPreset("Speed", QUICK_START_DRILL.copy(targetReps = 50)))
        assertEquals(listOf(50L, 20L), repository.observeDrillPresets().first().map { it.targetReps })
    }

    @Test
    fun presetsComeBackFromStorageAsTheSameSetup() = runBlocking {
        val repository = repository()
        val config = DrillConfig(goalMode = DrillGoalMode.TIME, intervalSeconds = 1.5f, selectedDirections = CourtDirection.BACK_ONLY, fakeCuesEnabled = true)
        repository.saveDrillPreset("Back", config)
        assertEquals(config, repository.observeDrillPresets().first().single().toDrillConfig())
    }

    @Test
    fun patternsTravelInBackupsAndOlderSnapshotsStillImport() = runBlocking {
        val repository = repository()
        val saved = repository.patterns.save(null, "Mine", "About it", steps)
        assertTrue(repository.hasUserData())
        val data = repository.backupSnapshot()
        assertEquals(1, data.counts(0).patterns)
        val snapshot = AutoBackupSnapshot(AutoBackupFormat.FORMAT_VERSION, BadmintonDatabase.Schema.version, counts = data.counts(0), data = data)
        assertFalse(snapshot.isEmpty)
        val check = AutoBackupFormat.check(AutoBackupFormat.encode(snapshot), "{}", BadmintonDatabase.Schema.version)
        val contents = BackupContents(BackupManifest(), BackupSettings(), assertIs<SnapshotCheck.Valid>(check).snapshot.data, emptyList())

        repository.deleteAllData()
        assertFalse(repository.hasUserData())
        repository.applyRestore(BackupMerge.plan(BackupData(), emptySet(), contents, RestoreMode.MERGE, false), requireEmpty = true)
        assertEquals(listOf(saved), repository.patterns.observeAll().first())
        // Merging the same backup again adds nothing.
        assertEquals(0, BackupMerge.plan(repository.backupSnapshot(), emptySet(), contents, RestoreMode.MERGE, false).rowCount)

        val old = """{"formatVersion":3,"schemaVersion":10,"counts":{"presets":1},"data":{"presets":[{"name":"Speed"}]}}"""
        val oldCheck = AutoBackupFormat.check(old, "{}", BadmintonDatabase.Schema.version)
        assertTrue(assertIs<SnapshotCheck.Valid>(oldCheck).snapshot.data.patterns.isEmpty())
    }

    @Test
    fun mergingBackupsRenamesClashesAndSkipsUnplayablePatterns() {
        val mine = BackupPattern("a", "Mine", "", "BACK_LEFT", 1, 5)
        val incoming = listOf(mine, mine.copy(steps = "FRONT_LEFT"), mine.copy(id = "b", steps = "NOWHERE"), mine.copy(id = "c", name = "Later", version = 9))
        val added = BackupMerge.newPatterns(listOf(mine), incoming).single()
        assertEquals("Mine (2)", added.name)
        assertEquals("FRONT_LEFT", added.steps)
        assertNotEquals("a", added.id)
    }
}
