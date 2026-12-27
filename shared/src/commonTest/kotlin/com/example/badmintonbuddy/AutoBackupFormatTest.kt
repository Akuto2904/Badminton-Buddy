package com.example.badmintonbuddy

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class AutoBackupFormatTest {
    private val schema = 8L
    private val data = BackupData(
        drills = listOf(BackupDrill(completedAtMillis = 100, goalMode = "Rep Limit", totalReps = 12)),
        matches = listOf(BackupMatch(createdAtMillis = 200, nameA1 = "Ana", nameB1 = "Ben"))
    )
    private val snapshot = AutoBackupSnapshot(
        formatVersion = AutoBackupFormat.FORMAT_VERSION, schemaVersion = schema, createdAtMillis = 1,
        onboarded = true, counts = data.counts(0), data = data
    )
    private val settings = AutoBackupFormat.encode(BackupSettings(playerName = "Dana"))

    @Test
    fun validSnapshotRoundTrips() {
        val check = AutoBackupFormat.check(AutoBackupFormat.encode(snapshot), settings, schema)
        assertIs<SnapshotCheck.Valid>(check)
        assertEquals(snapshot, check.snapshot)
        assertEquals("Dana", check.settings.playerName)
    }

    @Test
    fun noFilesIsMissing() {
        assertEquals(SnapshotCheck.Missing, AutoBackupFormat.check(null, null, schema))
    }

    @Test
    fun corruptOrPartialSnapshotsAreRejected() {
        val json = AutoBackupFormat.encode(snapshot)
        assertIs<SnapshotCheck.Corrupt>(AutoBackupFormat.check("{not json", settings, schema))
        assertIs<SnapshotCheck.Corrupt>(AutoBackupFormat.check(json.take(json.length / 2), settings, schema), "truncated")
        assertIs<SnapshotCheck.Corrupt>(AutoBackupFormat.check(json, null, schema), "settings.json missing")
        assertIs<SnapshotCheck.Corrupt>(AutoBackupFormat.check(null, settings, schema), "snapshot.json missing")
        assertIs<SnapshotCheck.Corrupt>(AutoBackupFormat.check(json, "[1,2", schema), "settings.json corrupt")
        val wrongCounts = AutoBackupFormat.encode(snapshot.copy(counts = snapshot.counts.copy(drills = 5)))
        assertIs<SnapshotCheck.Corrupt>(AutoBackupFormat.check(wrongCounts, settings, schema), "counts don't match rows")
        assertIs<SnapshotCheck.Corrupt>(AutoBackupFormat.check("{}", settings, schema), "no version")
    }

    @Test
    fun newerFormatOrSchemaIsSkipped() {
        val newerFormat = AutoBackupFormat.encode(snapshot.copy(formatVersion = AutoBackupFormat.FORMAT_VERSION + 1))
        assertIs<SnapshotCheck.Newer>(AutoBackupFormat.check(newerFormat, settings, schema))
        val newerSchema = AutoBackupFormat.encode(snapshot.copy(schemaVersion = schema + 1))
        assertIs<SnapshotCheck.Newer>(AutoBackupFormat.check(newerSchema, settings, schema))
    }

    @Test
    fun olderSchemaWithMissingFieldsImportsWithDefaults() {
        val old = """{"formatVersion":1,"schemaVersion":3,"counts":{"drills":1},
            "data":{"drills":[{"completedAtMillis":42,"goalMode":"Rep Limit"}]},"futureField":true}"""
        val check = AutoBackupFormat.check(old, "{}", schema)
        assertIs<SnapshotCheck.Valid>(check)
        val drill = check.snapshot.data.drills.single()
        assertEquals(42, drill.completedAtMillis)
        assertEquals(0, drill.detailVersion)
        assertEquals(null, drill.averageSpeedMs)
        assertEquals(null, check.settings.playerName, "missing settings leave the current ones alone")
    }

    @Test
    fun emptySnapshotHasNothingToRestore() {
        assertTrue(AutoBackupSnapshot(formatVersion = 1, schemaVersion = schema).isEmpty)
        assertTrue(!snapshot.isEmpty)
        assertTrue(!AutoBackupSnapshot(formatVersion = 1, schemaVersion = schema, onboarded = true).isEmpty, "onboarded with no rows still restores the profile")
    }

    @Test
    fun welcomeBackMessage() {
        assertEquals(
            "Welcome back: restored 42 drills and 7 matches from your Google backup. Form videos aren't included in automatic backups.",
            AutoBackupFormat.welcomeBackMessage(BackupCounts(drills = 42, matches = 7))
        )
        assertTrue(AutoBackupFormat.welcomeBackMessage(BackupCounts(drills = 1, matches = 1)).contains("1 drill and 1 match "))
        assertTrue(AutoBackupFormat.welcomeBackMessage(BackupCounts(drills = 5)).contains("restored 5 drills from"))
        assertTrue(AutoBackupFormat.welcomeBackMessage(BackupCounts(matches = 2, presets = 3)).contains("restored 2 matches from"))
        assertTrue(AutoBackupFormat.welcomeBackMessage(BackupCounts(presets = 3, bookmarks = 1)).contains("restored 3 presets and 1 bookmark from"))
        assertTrue(
            AutoBackupFormat.welcomeBackMessage(BackupCounts(presets = 3, patterns = 2, bookmarks = 1))
                .contains("restored 3 presets, 2 patterns and 1 bookmark from")
        )
        assertEquals(
            "Welcome back: restored your profile and settings from your Google backup. Form videos aren't included in automatic backups.",
            AutoBackupFormat.welcomeBackMessage(BackupCounts())
        )
    }
}
