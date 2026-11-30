package com.example.badmintonbuddy

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.example.badmintonbuddy.db.BadmintonDatabase
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** Restore against a real SQLite database: transactions, Replace and Merge-twice. */
class BackupDatabaseHostTest {
    private fun repository(): DrillHistoryRepository {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        BadmintonDatabase.Schema.create(driver)
        return DrillHistoryRepository(driver)
    }

    private fun drill(at: Long, reps: Long = 10) = BackupDrill(
        completedAtMillis = at, goalMode = "Rep Limit", totalSets = 1, totalReps = reps, paceSeconds = 2.0, zonesCount = 6,
        detailVersion = 1, directionsCsv = "FRONT_LEFT", averageSpeedMs = 2.1, topSpeedMs = 3.4, directionSpeeds = "FRONT_LEFT:4:21:34"
    )

    private val backupData = BackupData(
        drills = listOf(drill(300), drill(100)),
        matches = listOf(BackupMatch(1_000, 1_500, "SINGLES", "Ana", "", "Ben", "", 21, 3, true, 2, 0, "21-3;21-5", "COMPLETED")),
        presets = listOf(BackupPreset(name = "Newer", targetReps = 30), BackupPreset(name = "Older", targetReps = 10)),
        bookmarks = listOf(BackupBookmark("technique:net", "Net", "Net play"), BackupBookmark("technique:serve", "Serving", "Serve"))
    )
    private val backup = BackupContents(BackupManifest(formatVersion = 1), BackupSettings(), backupData, emptyList())

    private suspend fun DrillHistoryRepository.seedOldData() {
        logCompletedDrill("Time Limit", 1, 5, 2f, 4, completedAtMillis = 50)
        saveDrillPreset("Old preset", DrillConfig())
        toggleSavedTrainingSection("technique:old", "Old", "Old", "", currentlySaved = false)
        val oldMatch = BackupMatch(10, 20, "SINGLES", "Old", "", "Rival", "", 21, 1, true, 1, 0, "21-19", "COMPLETED")
        applyRestore(RestorePlan(false, emptyList(), listOf(oldMatch), emptyList(), emptyList(), emptyList(), null))
    }

    @Test
    fun replaceRestoresEverythingAndLeavesNothingOld() = runBlocking {
        val repo = repository()
        repo.seedOldData()
        val plan = BackupMerge.plan(repo.backupSnapshot(), emptySet(), backup, RestoreMode.REPLACE, false)
        repo.applyRestore(plan)

        val after = repo.backupSnapshot()
        assertEquals(backupData.drills.toSet(), after.drills.toSet())
        assertEquals(backupData.matches, after.matches)
        assertEquals(backupData.presets, after.presets, "presets keep their order (newest first)")
        assertEquals(backupData.bookmarks, after.bookmarks, "bookmarks keep their order")
    }

    @Test
    fun mergeTwiceAddsNoDuplicates() = runBlocking {
        val repo = repository()
        repo.seedOldData()
        val before = repo.backupSnapshot()
        repeat(2) {
            repo.applyRestore(BackupMerge.plan(repo.backupSnapshot(), emptySet(), backup, RestoreMode.MERGE, false))
        }
        val after = repo.backupSnapshot()
        assertEquals(before.drills.size + 2, after.drills.size)
        assertEquals(before.matches.size + 1, after.matches.size)
        assertEquals(before.presets.size + 2, after.presets.size)
        assertEquals(before.bookmarks.size + 2, after.bookmarks.size)
        assertTrue(after.drills.containsAll(before.drills), "nothing already here is lost")
    }

    @Test
    fun aFailurePartWayThroughRollsBackCompletely() = runBlocking {
        val repo = repository()
        repo.seedOldData()
        val before = repo.backupSnapshot()
        val plan = BackupMerge.plan(before, emptySet(), backup, RestoreMode.REPLACE, false)

        // Fails after the wipe and three inserted rows.
        assertFailsWith<IllegalStateException> {
            repo.applyRestore(plan, afterRow = { if (it == 3) error("disk full") })
        }
        assertEquals(before, repo.backupSnapshot())

        // Fails at the very end (as when moving clips into place fails).
        assertFailsWith<IllegalStateException> {
            repo.applyRestore(plan, beforeCommit = { error("clip move failed") })
        }
        assertEquals(before, repo.backupSnapshot())
    }

    @Test
    fun fullRoundTripThroughAnEncryptedFile() = runBlocking {
        val source = repository()
        source.applyRestore(BackupMerge.plan(BackupData(), emptySet(), backup, RestoreMode.REPLACE, false))
        val snapshot = source.backupSnapshot()

        val header = BackupCrypto.newHeader(iterations = 1_000)
        val key = BackupCrypto.deriveKeyBlocking("a long password", header)
        val out = ByteArrayBackupOutput()
        BackupArchive.write(out, header, key, BackupManifest(formatVersion = 1), BackupSettings(), snapshot, emptyList(), null)

        val input = ByteArrayBackupInput(out.toByteArray())
        val (h, k) = BackupArchive.openBlocking(input, "a long password")
        val contents = BackupArchive.read(input, h, k, null)

        val target = repository()
        target.applyRestore(BackupMerge.plan(target.backupSnapshot(), emptySet(), contents, RestoreMode.REPLACE, false))
        assertEquals(snapshot, target.backupSnapshot())
    }
}
