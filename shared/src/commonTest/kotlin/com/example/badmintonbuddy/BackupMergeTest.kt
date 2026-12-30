package com.example.badmintonbuddy

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BackupMergeTest {
    private fun drill(at: Long, reps: Long = 10) = BackupDrill(completedAtMillis = at, goalMode = "Rep Limit", totalSets = 1, totalReps = reps, zonesCount = 6)
    private fun match(at: Long, a: String = "Ana", b: String = "Ben") = BackupMatch(createdAtMillis = at, nameA1 = a, nameB1 = b, setScores = "21-10")
    private fun preset(name: String, reps: Long = 20) = BackupPreset(name = name, goalMode = "Rep Limit", targetReps = reps)
    private fun clip(id: String) = BackupClip(id, "Clip $id", 1, sizeBytes = 10)

    private val phone = BackupData(
        drills = listOf(drill(100), drill(200)),
        matches = listOf(match(1000)),
        presets = listOf(preset("Speed drill", reps = 20)),
        bookmarks = listOf(BackupBookmark("technique:serve", "Serving", "Serve"))
    )

    private val backup = BackupContents(
        manifest = BackupManifest(formatVersion = 1, includesVideos = true),
        settings = BackupSettings(playerName = "From backup", darkModeEnabled = true),
        data = BackupData(
            drills = listOf(drill(100), drill(200, reps = 99), drill(300)),
            matches = listOf(match(1000, " ana ", "BEN"), match(1000, "Ana", "Cara"), match(2000)),
            presets = listOf(preset("Speed drill", reps = 20), preset("Speed drill", reps = 30), preset("Footwork")),
            bookmarks = listOf(BackupBookmark("technique:serve", "Serving", "Serve"), BackupBookmark("technique:net", "Net", "Net play"))
        ),
        clips = listOf(clip("a"), clip("b"))
    )

    @Test
    fun mergeAddsOnlyWhatIsNew() {
        val plan = BackupMerge.plan(phone, setOf("a"), backup, RestoreMode.MERGE, restoreSettings = false)
        assertFalse(plan.wipeFirst)
        // drill(100) is already here; same time but different reps is a different session.
        assertEquals(listOf(drill(200, reps = 99), drill(300)), plan.drills)
        // Names compare trimmed and case-insensitively; a different opponent is a different match.
        assertEquals(listOf(match(1000, "Ana", "Cara"), match(2000)), plan.matches)
        assertEquals(listOf("technique:net"), plan.bookmarks.map { it.sectionId })
        assertEquals(listOf("b"), plan.clips.map { it.id })
    }

    @Test
    fun presetNameClashIsRenamedAndIdenticalPresetSkipped() {
        val plan = BackupMerge.plan(phone, emptySet(), backup, RestoreMode.MERGE, restoreSettings = false)
        assertEquals(listOf("Speed drill (2)" to 30L, "Footwork" to 20L), plan.presets.map { it.name to it.targetReps })
    }

    @Test
    fun mergingTwiceAddsNothingTheSecondTime() {
        val first = BackupMerge.plan(phone, emptySet(), backup, RestoreMode.MERGE, false)
        val afterFirst = BackupData(
            drills = phone.drills + first.drills,
            matches = phone.matches + first.matches,
            presets = phone.presets + first.presets,
            bookmarks = phone.bookmarks + first.bookmarks
        )
        val second = BackupMerge.plan(afterFirst, backup.clips.map { it.id }.toSet(), backup, RestoreMode.MERGE, false)
        assertEquals(0, second.rowCount)
        assertTrue(second.clips.isEmpty())
    }

    @Test
    fun uniqueNamesCountUp() {
        assertEquals("Speed drill (3)", BackupMerge.uniqueName("Speed drill", setOf("Speed drill", "Speed drill (2)")))
        assertEquals("Speed drill (3)", BackupMerge.uniqueName("Speed drill (2)", setOf("Speed drill", "Speed drill (2)")))
        assertEquals("New", BackupMerge.uniqueName("New", setOf("Speed drill")))
    }

    @Test
    fun settingsAreLeftAloneUnlessChosen() {
        assertNull(BackupMerge.plan(phone, emptySet(), backup, RestoreMode.MERGE, restoreSettings = false).settings)
        assertEquals(backup.settings, BackupMerge.plan(phone, emptySet(), backup, RestoreMode.MERGE, restoreSettings = true).settings)
    }

    @Test
    fun replaceRestoresEverythingInTheBackup() {
        val plan = BackupMerge.plan(phone, setOf("a"), backup, RestoreMode.REPLACE, restoreSettings = false)
        assertTrue(plan.wipeFirst)
        assertEquals(backup.data.drills, plan.drills)
        assertEquals(backup.data.bookmarks, plan.bookmarks)
        assertEquals(listOf("a", "b"), plan.clips.map { it.id })
        assertEquals(backup.settings, plan.settings, "Replace always restores settings")
        // The backup's own two "Speed drill"s keep apart under distinct names.
        assertEquals(listOf("Speed drill", "Speed drill (2)", "Footwork"), plan.presets.map { it.name })
        assertEquals(backup.data.matches, plan.matches)
    }

    private class MapStore : KeyValueStore {
        val values = mutableMapOf<String, Any>()
        override val keys: Set<String> get() = values.keys.toSet()
        override fun hasKey(key: String) = key in values
        override fun getString(key: String) = values[key] as? String
        override fun getBoolean(key: String) = values[key] as? Boolean
        override fun getFloat(key: String) = values[key] as? Float
        override fun putString(key: String, value: String) { values[key] = value }
        override fun putBoolean(key: String, value: Boolean) { values[key] = value }
        override fun putFloat(key: String, value: Float) { values[key] = value }
        override fun remove(key: String) { values.remove(key) }
    }

    @Test
    fun settingsRoundTripThroughABackup() {
        val source = SettingsStore(MapStore()).also { it.load() }
        source.setPlayerName("Ana")
        source.setSkillLevel("Advanced")
        source.setThemeMode(ThemeMode.DARK)
        source.setTextScale(1.2f)
        source.setVoiceConfirmationsSpoken(false)
        source.setLastBackupMillis(123)

        val target = SettingsStore(MapStore()).also { it.load() }
        target.setOnboardingComplete(true)
        target.restoreBackupSettings(source.backupSettings())
        assertEquals("Ana", target.playerName.value)
        assertEquals("Advanced", target.skillLevel.value)
        assertEquals(ThemeMode.DARK, target.themeMode.value)
        assertEquals(1.2f, target.textScale.value)
        assertFalse(target.voiceConfirmationsSpoken.value)
        assertTrue(target.onboardingComplete.value, "onboarding stays with the phone")
        assertNull(target.lastBackupMillis.value, "the last-backup time stays with the phone")
    }

    @Test
    fun olderSettingsWithMissingFieldsChangeNothingElse() {
        val target = SettingsStore(MapStore()).also { it.load() }
        target.setPlayerName("Ben")
        target.setHighContrastMode(true)
        target.restoreBackupSettings(BackupSettings(skillLevel = "Intermediate", textScale = 9f))
        assertEquals("Ben", target.playerName.value)
        assertTrue(target.highContrastMode.value)
        assertEquals("Intermediate", target.skillLevel.value)
        assertEquals(2.0f, target.textScale.value, "restored values are validated like any other")
    }

    @Test
    fun lastBackupTimeSurvivesARestart() {
        val map = MapStore()
        SettingsStore(map).also { it.load() }.setLastBackupMillis(1_764_500_000_000)
        assertEquals(1_764_500_000_000, SettingsStore(map).also { it.load() }.lastBackupMillis.value)
    }
}
