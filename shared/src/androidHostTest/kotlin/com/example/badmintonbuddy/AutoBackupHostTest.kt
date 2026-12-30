package com.example.badmintonbuddy

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.example.badmintonbuddy.db.BadmintonDatabase
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** Automatic backup against a real (in-memory) SQLite database and a temp folder. */
class AutoBackupHostTest {
    private val dirs = mutableListOf<File>()

    @AfterTest
    fun cleanUp() = dirs.forEach { it.deleteRecursively() }

    private fun tempStore() = AutoBackupStore(Files.createTempDirectory("auto_backup").toFile().also { dirs += it })

    private fun repository(): DrillHistoryRepository {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        BadmintonDatabase.Schema.create(driver)
        return DrillHistoryRepository(driver)
    }

    private class MapStore : KeyValueStore {
        val values = mutableMapOf<String, Any>()
        override val keys get() = values.keys.toSet()
        override fun hasKey(key: String) = key in values
        override fun getString(key: String) = values[key] as? String
        override fun getBoolean(key: String) = values[key] as? Boolean
        override fun getFloat(key: String) = values[key] as? Float
        override fun putString(key: String, value: String) { values[key] = value }
        override fun putBoolean(key: String, value: Boolean) { values[key] = value }
        override fun putFloat(key: String, value: Float) { values[key] = value }
        override fun remove(key: String) { values.remove(key) }
    }

    private fun settings() = SettingsStore(MapStore()).apply { load() }

    private fun engine(
        repo: DrillHistoryRepository,
        store: AutoBackupStore,
        settings: SettingsStore = settings(),
        afterRow: (Int) -> Unit = {}
    ) = AutoBackupEngine(repo, settings, store, BadmintonDatabase.Schema.version, afterImportedRow = afterRow)

    private val data = BackupData(
        drills = listOf(
            BackupDrill(
                completedAtMillis = 300, goalMode = "Rep Limit", totalSets = 2, totalReps = 20, paceSeconds = 2.0, zonesCount = 6,
                detailVersion = 1, directionsCsv = "FRONT_LEFT", averageSpeedMs = 2.1, topSpeedMs = 3.4, directionSpeeds = "FRONT_LEFT:4:21:34"
            ),
            BackupDrill(completedAtMillis = 100, goalMode = "Time Limit", totalReps = 8)
        ),
        matches = listOf(BackupMatch(1_000, 1_500, "SINGLES", "Ana", "", "Ben", "", 21, 3, true, 2, 0, "21-3;21-5", "COMPLETED")),
        presets = listOf(BackupPreset(name = "Newer", targetReps = 30), BackupPreset(name = "Older", targetReps = 10)),
        bookmarks = listOf(BackupBookmark("technique:net", "Net", "Net play"), BackupBookmark("technique:serve", "Serving", "Serve"))
    )

    private suspend fun seeded(): DrillHistoryRepository = repository().apply {
        applyRestore(RestorePlan(false, data.drills, data.matches, data.presets, data.bookmarks, emptyList(), null))
    }

    @Test
    fun snapshotRoundTripIntoAnEmptyDatabase() = runBlocking {
        val source = seeded()
        val store = tempStore()
        val sourceSettings = settings().apply { setPlayerName("Dana"); setOnboardingComplete(true) }
        engine(source, store, sourceSettings).writeSnapshot()

        val target = repository()
        val targetSettings = settings()
        val result = engine(target, store, targetSettings).restoreIfNeeded()

        assertEquals(AutoRestoreResult.Restored(BackupCounts(2, 1, 2, 2, 0)), result)
        assertEquals(source.backupSnapshot(), target.backupSnapshot())
        assertTrue(targetSettings.onboardingComplete.value, "onboarding is skipped after a restore")
    }

    @Test
    fun settingsComeBack() = runBlocking {
        val store = tempStore()
        val before = settings().apply {
            setPlayerName("Dana")
            setSkillLevel("Advanced")
            setEquipmentBudget("Premium")
            setThemeMode(ThemeMode.LIGHT)
            setHighContrastMode(true)
            setTextScale(1.2f)
            setAudioEnabled(false)
            setVoiceConfirmationsSpoken(false)
            setOnboardingComplete(true)
        }
        engine(seeded(), store, before).writeSnapshot()

        val after = settings()
        engine(repository(), store, after).restoreIfNeeded()
        assertEquals("Dana", after.playerName.value)
        assertEquals("Advanced", after.skillLevel.value)
        assertEquals("Premium", after.equipmentBudget.value)
        assertEquals(ThemeMode.LIGHT, after.themeMode.value)
        assertTrue(after.highContrastMode.value)
        assertEquals(1.2f, after.textScale.value)
        assertFalse(after.audioEnabled.value)
        assertFalse(after.voiceConfirmationsSpoken.value)
        assertTrue(after.onboardingComplete.value)
    }

    @Test
    fun neverImportsOverExistingData() = runBlocking {
        val store = tempStore()
        engine(seeded(), store).writeSnapshot()

        val target = repository()
        target.logCompletedDrill("Time Limit", 1, 5, 2f, 4, completedAtMillis = 50)
        val before = target.backupSnapshot()
        val targetSettings = settings()
        assertEquals(AutoRestoreResult.LiveDataKept, engine(target, store, targetSettings).restoreIfNeeded())
        assertEquals(before, target.backupSnapshot())
        assertFalse(targetSettings.onboardingComplete.value)
    }

    @Test
    fun noSnapshotOrAnEmptyOneRestoresNothing() = runBlocking {
        val store = tempStore()
        assertEquals(AutoRestoreResult.NothingToRestore, engine(repository(), store).restoreIfNeeded())
        // A snapshot taken right after "Reset all app data": no rows and not onboarded.
        engine(repository(), store).writeSnapshot()
        val target = repository()
        assertEquals(AutoRestoreResult.NothingToRestore, engine(target, store).restoreIfNeeded())
        assertFalse(target.hasUserData())
    }

    @Test
    fun aNewUserIsNeverToldTheirDataWasRestored() = runBlocking {
        val store = tempStore()
        val repo = repository()
        val prefs = settings()
        assertEquals(AutoRestoreResult.NothingToRestore, engine(repo, store, prefs).restoreIfNeeded(firstLaunch = true))
        prefs.setPlayerName("Dana")
        prefs.setOnboardingComplete(true)
        engine(repo, store, prefs).writeSnapshot()

        // Still nothing saved, so the database stays empty while the snapshot holds the profile.
        prefs.setPlayerName("Dana B")
        repeat(3) {
            assertEquals(AutoRestoreResult.NothingToRestore, engine(repo, store, prefs).restoreIfNeeded(firstLaunch = false))
            assertEquals("Dana B", prefs.playerName.value, "a newer change isn't undone by the snapshot")
        }
    }

    @Test
    fun aRestoreIsReportedOncePerInstall() = runBlocking {
        // With drills and matches, and with only a profile (which leaves the database empty).
        for (source in listOf(seeded(), repository())) {
            val store = tempStore()
            engine(source, store, settings().apply { setPlayerName("Dana"); setOnboardingComplete(true) }).writeSnapshot()

            repeat(2) { install ->
                val repo = repository()
                val prefs = settings()
                assertIs<AutoRestoreResult.Restored>(engine(repo, store, prefs).restoreIfNeeded(firstLaunch = true), "install $install")
                assertEquals("Dana", prefs.playerName.value)
                engine(repo, store, prefs).writeSnapshot()
                repeat(2) {
                    val later = engine(repo, store, prefs).restoreIfNeeded(firstLaunch = false)
                    assertFalse(later is AutoRestoreResult.Restored, "launch after install $install: $later")
                }
            }
        }
    }

    @Test
    fun aBackupThatCouldNotBeReadIsStillRestoredAfterAnUpdate() = runBlocking {
        val store = tempStore()
        engine(seeded(), store).writeSnapshot()
        val json = store.readSnapshot()!!
        val newer = json.replace("\"schemaVersion\":${BadmintonDatabase.Schema.version}", "\"schemaVersion\":999")
        store.write(newer, store.readSettings()!!)

        val repo = repository()
        val prefs = settings()
        assertIs<AutoRestoreResult.Skipped>(engine(repo, store, prefs).restoreIfNeeded(firstLaunch = true))
        prefs.setOnboardingComplete(true)
        engine(repo, store, prefs).writeSnapshot()
        assertEquals(AutoRestoreResult.NothingToRestore, engine(repo, store, prefs).restoreIfNeeded(firstLaunch = false))
        assertEquals(newer, store.readUnrestored().first, "the unread backup is still kept")

        // The updated app understands the newer schema.
        val updated = AutoBackupEngine(repo, prefs, store, schemaVersion = 999)
        assertIs<AutoRestoreResult.Restored>(updated.restoreIfNeeded(firstLaunch = false))
        assertEquals(2, repo.backupSnapshot().drills.size)
        assertEquals(AutoRestoreResult.LiveDataKept, updated.restoreIfNeeded(firstLaunch = false))
    }

    @Test
    fun corruptPartialOrNewerSnapshotsAreSkippedAndKept() = runBlocking {
        val good = tempStore()
        engine(seeded(), good).writeSnapshot()
        val json = good.readSnapshot()!!
        val settingsJson = good.readSettings()!!

        val bad = listOf(
            "{broken" to settingsJson,
            json.take(json.length / 2) to settingsJson,
            json.replace("\"drills\":2", "\"drills\":3") to settingsJson,
            json.replace("\"formatVersion\":${AutoBackupFormat.FORMAT_VERSION}", "\"formatVersion\":99") to settingsJson,
            json.replace("\"schemaVersion\":${BadmintonDatabase.Schema.version}", "\"schemaVersion\":999") to settingsJson
        )
        for ((snapshot, settingsText) in bad) {
            val store = tempStore()
            store.write(snapshot, settingsText)
            val target = repository()
            val targetSettings = settings()
            val result = engine(target, store, targetSettings).restoreIfNeeded()
            assertIs<AutoRestoreResult.Skipped>(result, snapshot.take(60))
            assertFalse(target.hasUserData(), "nothing imported")
            assertFalse(targetSettings.onboardingComplete.value, "onboarding still runs")
            assertEquals(snapshot, store.readSnapshot(), "the snapshot file is kept")
            assertEquals(snapshot, store.readUnrestored().first, "and a copy survives the next refresh")
        }
        // Settings missing = partial.
        val store = tempStore()
        store.write(json, settingsJson)
        store.settingsFile.delete()
        assertIs<AutoRestoreResult.Skipped>(engine(repository(), store).restoreIfNeeded())
        Unit
    }

    @Test
    fun aFailureMidImportRollsBackCompletely() = runBlocking {
        val store = tempStore()
        engine(seeded(), store, settings().apply { setPlayerName("Dana"); setOnboardingComplete(true) }).writeSnapshot()
        val snapshotBefore = store.readSnapshot()

        val target = repository()
        val targetSettings = settings()
        val result = engine(target, store, targetSettings, afterRow = { if (it == 4) throw IllegalStateException("disk full") }).restoreIfNeeded()

        assertIs<AutoRestoreResult.Skipped>(result)
        assertFalse(target.hasUserData(), "no partial rows")
        assertEquals(BackupData(), target.backupSnapshot())
        assertFalse(targetSettings.onboardingComplete.value)
        assertEquals("Player", targetSettings.playerName.value, "settings untouched")
        assertEquals(snapshotBefore, store.readSnapshot(), "snapshot kept")

        // With the problem gone, the kept snapshot still imports.
        assertIs<AutoRestoreResult.Restored>(engine(target, store, targetSettings).restoreIfNeeded())
        assertEquals("Dana", targetSettings.playerName.value)
    }

    @Test
    fun aCrashBeforeTheRenameLeavesThePreviousSnapshot() {
        val store = tempStore()
        store.write("""{"v":1}""", """{"s":1}""")
        assertFailsWith<IOException> {
            store.write("""{"v":2}""", """{"s":2}""", beforeRename = { throw IOException("process killed") })
        }
        assertEquals("""{"v":1}""", store.readSnapshot())
        assertEquals("""{"s":1}""", store.readSettings())

        // Crash between the settings rename and the snapshot rename: the old snapshot is still whole.
        var renames = 0
        assertFailsWith<IOException> {
            store.write("""{"v":3}""", """{"s":3}""", beforeRename = { if (renames++ == 1) throw IOException("process killed") })
        }
        assertEquals("""{"v":1}""", store.readSnapshot())
        assertEquals("""{"s":3}""", store.readSettings())

        // The next write replaces the leftover temp file and succeeds.
        store.write("""{"v":4}""", """{"s":4}""")
        assertEquals("""{"v":4}""", store.readSnapshot())
        assertFalse(File(store.dir, "${AutoBackupFormat.STAGING_DIR}/${AutoBackupFormat.SNAPSHOT}.tmp").exists())
    }

    @Test
    fun manyQuickChangesProduceOneWrite() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val writes = AtomicInteger()
        val throttle = SnapshotThrottle(
            scope = scope, minIntervalMs = 1_000, coalesceMs = 150,
            now = System::currentTimeMillis, write = { writes.incrementAndGet() }
        )
        try {
            repeat(50) { throttle.request() }
            delay(600)
            assertEquals(1, writes.get(), "a burst of 50 changes is one write")

            repeat(10) { throttle.request() }
            delay(200)
            assertEquals(1, writes.get(), "at most one write per interval")
            delay(1_200)
            assertEquals(2, writes.get(), "the pending change is written once the interval passes")

            throttle.flush()
            assertEquals(2, writes.get(), "nothing pending, nothing written")
            throttle.request()
            delay(50)
            throttle.flush()
            assertEquals(3, writes.get(), "flush writes a pending change immediately")
            delay(1_300)
            assertEquals(3, writes.get(), "and the scheduled write doesn't repeat it")
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun repositoryChangesAreObserved() = runBlocking {
        val repo = repository()
        val seen = AtomicInteger()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            scope.launch { repo.observeBackedUpChanges().collect { seen.incrementAndGet() } }
            delay(200)
            assertEquals(0, seen.get(), "no emission for the current state")
            repo.saveDrillPreset("P", DrillConfig())
            delay(200)
            assertTrue(seen.get() >= 1)
        } finally {
            scope.cancel()
        }
    }
}
