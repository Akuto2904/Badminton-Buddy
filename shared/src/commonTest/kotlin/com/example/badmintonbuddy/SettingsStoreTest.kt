package com.example.badmintonbuddy

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SettingsStoreTest {
    private class MapStore(val values: MutableMap<String, Any> = mutableMapOf()) : KeyValueStore {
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

    private class RecordingStore(map: MapStore) : SettingsStore(map) {
        val schedules = mutableListOf<Boolean>()
        var permissionRequests = 0
        override fun scheduleReminders(enabled: Boolean) { schedules += enabled }
        override fun requestReminderPermission() { permissionRequests++ }
    }

    private fun loaded(map: MapStore = MapStore()) = SettingsStore(map).also { it.load() }

    @Test
    fun freshInstallStartsWithDefaultsAndNeedsOnboarding() {
        val settings = loaded()
        assertEquals("Player", settings.playerName.value)
        assertEquals("Beginner", settings.skillLevel.value)
        assertEquals("Value", settings.equipmentBudget.value)
        assertTrue(settings.audioEnabled.value)
        assertFalse(settings.onboardingComplete.value)
        assertEquals(ThemeMode.SYSTEM, settings.themeMode.value)
        assertEquals(1.0f, settings.textScale.value)
    }

    @Test
    fun newInstallStartsOn3x15WithoutTheTip() {
        val map = MapStore()
        val settings = loaded(map)
        assertEquals(ScoreConfig.STANDARD_15, settings.scoreConfig.value)
        assertFalse(settings.scoringFormatTipPending.value)
        assertTrue(settings.matchPromptsEnabled.value)
        assertEquals(ScoreConfig.STANDARD_15, loaded(map).scoreConfig.value, "kept on the next launch")
    }

    @Test
    fun existingUserKeeps3x21AndSeesTheTipOnce() {
        // A phone that ran an older build: settings exist, but no scoring format was ever stored.
        val map = MapStore(mutableMapOf("single_profile_settings" to true, "onboarding_complete" to true))
        val settings = loaded(map)
        assertEquals(ScoreConfig.CLASSIC_21, settings.scoreConfig.value)
        assertTrue(settings.scoringFormatTipPending.value)
        assertTrue(loaded(map).scoringFormatTipPending.value, "until dismissed")
        settings.dismissScoringFormatTip()
        val next = loaded(map)
        assertFalse(next.scoringFormatTipPending.value)
        assertEquals(ScoreConfig.CLASSIC_21, next.scoreConfig.value)
    }

    @Test
    fun lastUsedFormatIsRemembered() {
        val map = MapStore()
        val custom = ScoreConfig(bestOf = 1, targetPoints = 11, winByTwo = true, matchType = MatchType.DOUBLES)
        loaded(map).setScoreConfig(custom)
        assertEquals(custom, loaded(map).scoreConfig.value)
        loaded(map).setMatchPromptsEnabled(false)
        assertFalse(loaded(map).matchPromptsEnabled.value)
        // Reset all app data behaves like a new install.
        val settings = loaded(map)
        settings.resetAll()
        assertEquals(ScoreConfig.STANDARD_15, settings.scoreConfig.value)
        assertFalse(settings.scoringFormatTipPending.value)
        assertTrue(settings.matchPromptsEnabled.value)
    }

    @Test
    fun settingsPersistAcrossRestarts() {
        val map = MapStore()
        val settings = loaded(map)
        settings.setPlayerName("  Ana  ")
        settings.setSkillLevel("Advanced")
        settings.setEquipmentBudget("Premium")
        settings.setAudioEnabled(false)
        settings.setOnboardingComplete(true)
        settings.setThemeMode(ThemeMode.DARK)
        settings.setHighContrastMode(true)
        settings.setTextScale(9f)

        val restarted = loaded(map)
        assertEquals("Ana", restarted.playerName.value)
        assertEquals("Advanced", restarted.skillLevel.value)
        assertEquals("Premium", restarted.equipmentBudget.value)
        assertFalse(restarted.audioEnabled.value)
        assertTrue(restarted.onboardingComplete.value, "later launches skip onboarding")
        assertEquals(ThemeMode.DARK, restarted.themeMode.value)
        assertTrue(restarted.highContrastMode.value)
        assertEquals(2.0f, restarted.textScale.value, "text size is clamped")
        assertTrue(map.keys.none { it.startsWith("account.") })
    }

    @Test
    fun theThemeFollowsThePhoneUntilLightOrDarkIsChosen() {
        val map = MapStore()
        val settings = loaded(map)
        assertFalse(settings.themeMode.value.isDark(phoneIsDark = false))
        assertTrue(settings.themeMode.value.isDark(phoneIsDark = true))

        settings.setThemeMode(ThemeMode.LIGHT)
        assertFalse(loaded(map).themeMode.value.isDark(phoneIsDark = true))
        settings.setThemeMode(ThemeMode.DARK)
        assertTrue(loaded(map).themeMode.value.isDark(phoneIsDark = false))
        settings.setThemeMode(ThemeMode.SYSTEM)
        assertEquals(ThemeMode.SYSTEM, loaded(map).themeMode.value, "going back to System is remembered too")
    }

    @Test
    fun theOldDarkModeSwitchCarriesOver() {
        assertEquals(ThemeMode.DARK, loaded(MapStore(mutableMapOf("dark_mode" to true))).themeMode.value)
        assertEquals(ThemeMode.LIGHT, loaded(MapStore(mutableMapOf("dark_mode" to false))).themeMode.value, "switched off by hand")
    }

    @Test
    fun theThemeTravelsInBackupsOldOnesIncluded() {
        ThemeMode.entries.forEach { mode ->
            val backup = loaded().apply { setThemeMode(mode) }.backupSettings()
            assertEquals(mode == ThemeMode.DARK, backup.darkModeEnabled, "older versions of the app read this")
            val restored = loaded().apply { setThemeMode(ThemeMode.DARK) }
            restored.restoreBackupSettings(backup)
            assertEquals(mode, restored.themeMode.value)
        }
        // Older backups say "off" both for "never touched" and for "switched off", so off means System.
        val fromOld = loaded()
        fromOld.restoreBackupSettings(BackupSettings(darkModeEnabled = true))
        assertEquals(ThemeMode.DARK, fromOld.themeMode.value)
        fromOld.restoreBackupSettings(BackupSettings(darkModeEnabled = false))
        assertEquals(ThemeMode.SYSTEM, fromOld.themeMode.value)
        fromOld.restoreBackupSettings(BackupSettings(playerName = "Ana", theme = "SEPIA"))
        assertEquals(ThemeMode.SYSTEM, fromOld.themeMode.value, "a theme this version doesn't know changes nothing")
    }

    @Test
    fun textSizePreviewAppliesLiveButOnlySavesWhenTheDragEnds() {
        val map = MapStore()
        val settings = loaded(map)
        settings.previewTextScale(1.2f)
        settings.previewTextScale(5f)
        assertEquals(2.0f, settings.textScale.value, "previews apply immediately, clamped")
        assertEquals(1.0f, loaded(map).textScale.value, "a preview alone is not saved")
        settings.setTextScale(settings.textScale.value)
        assertEquals(2.0f, loaded(map).textScale.value)
    }

    @Test
    fun textSizeSliderStopsAreTwoTenthsApartAndIncludeStandard() {
        val gap = (SettingsStore.MAX_TEXT_SCALE - SettingsStore.MIN_TEXT_SCALE) / (SettingsStore.TEXT_SCALE_STOPS - 1)
        assertEquals(0.2f, gap, 0.0001f)
        val stops = List(SettingsStore.TEXT_SCALE_STOPS) { SettingsStore.MIN_TEXT_SCALE + it * gap }
        assertTrue(stops.any { kotlin.math.abs(it - 1.0f) < 0.0001f }, "the default size is a stop")
        assertEquals(2.0f, stops.last(), 0.0001f)
    }

    @Test
    fun blankNameIsAllowedDuringOnboarding() {
        val settings = loaded()
        settings.setPlayerName("   ")
        settings.setOnboardingComplete(true)
        assertEquals("", settings.playerName.value, "the name is optional; Today shows a default")
    }

    @Test
    fun remindersScheduleFollowsTheToggle() {
        val map = MapStore()
        val settings = RecordingStore(map).also { it.load() }
        settings.setRemindersEnabled(true)
        settings.setRemindersEnabled(true)
        assertEquals(2, settings.permissionRequests)
        assertEquals(listOf(false, true), settings.schedules, "unchanged values don't reschedule")

        val restarted = RecordingStore(map).also { it.load() }
        assertTrue(restarted.remindersEnabled.value)
        assertEquals(listOf(true), restarted.schedules)
    }

    @Test
    fun resetAllClearsEverythingAndReturnsToOnboarding() {
        val map = MapStore()
        val settings = RecordingStore(map).also { it.load() }
        settings.setPlayerName("Ana")
        settings.setOnboardingComplete(true)
        settings.setRemindersEnabled(true)
        settings.setHighContrastMode(true)

        settings.resetAll()

        assertFalse(settings.onboardingComplete.value)
        assertEquals("Player", settings.playerName.value)
        assertFalse(settings.highContrastMode.value)
        assertFalse(settings.remindersEnabled.value)
        assertEquals(false, settings.schedules.last(), "reminders are switched off")
        assertFalse(loaded(map).onboardingComplete.value, "still reset after a restart")
    }

    @Test
    fun upgradeFromAccountsBuildKeepsTheSignedInPlayersSettings() {
        val map = MapStore(
            mutableMapOf(
                "account.ana@club.com.player_name" to "Ana",
                "account.ana@club.com.skill_level" to "Advanced",
                "account.ana@club.com.equipment_budget" to "Premium",
                "account.ana@club.com.onboarding_complete" to true,
                "account.ana@club.com.audio_enabled" to false,
                "account.ana@club.com.dark_mode" to true,
                "account.ana@club.com.text_scale_factor" to 1.3f,
                "account.ana@club.com.reminders_enabled" to true,
                "account.ana@club.com.migrated_from_device" to true
            )
        )
        val settings = loaded(map)
        assertEquals("Ana", settings.playerName.value)
        assertEquals("Advanced", settings.skillLevel.value)
        assertEquals("Premium", settings.equipmentBudget.value)
        assertTrue(settings.onboardingComplete.value, "no onboarding or sign-in after upgrading")
        assertFalse(settings.audioEnabled.value)
        assertEquals(ThemeMode.DARK, settings.themeMode.value)
        assertEquals(1.3f, settings.textScale.value)
        assertTrue(settings.remindersEnabled.value)
        assertTrue(map.keys.none { it.startsWith("account.") }, "per-account keys removed")

        // Migration runs once: later edits aren't overwritten on the next launch.
        settings.setPlayerName("Ana L.")
        assertEquals("Ana L.", loaded(map).playerName.value)
    }

    @Test
    fun upgradeWithSeveralAccountsKeepsAnOnboardedOne() {
        val map = MapStore(
            mutableMapOf(
                "account.zoe@club.com.player_name" to "Zoe",
                "account.zoe@club.com.onboarding_complete" to true,
                "account.ben@club.com.player_name" to "Ben",
                "account.ben@club.com.onboarding_complete" to false,
                "account.cat@club.com.player_name" to "Cat",
                "account.cat@club.com.onboarding_complete" to true
            )
        )
        val settings = loaded(map)
        assertEquals("Cat", settings.playerName.value, "first onboarded account, alphabetically")
        assertTrue(settings.onboardingComplete.value)
        assertTrue(map.keys.none { it.startsWith("account.") })
    }

    @Test
    fun upgradeFromEarlierNoAccountsBuildPrefersItsLocalProfile() {
        val map = MapStore(
            mutableMapOf(
                "account.ana@club.com.player_name" to "Ana",
                "account.ana@club.com.onboarding_complete" to true,
                "account.local.player_name" to "Me",
                "account.local.onboarding_complete" to true,
                "account.local.high_contrast_mode" to true
            )
        )
        val settings = loaded(map)
        assertEquals("Me", settings.playerName.value)
        assertTrue(settings.highContrastMode.value)
        assertTrue(settings.onboardingComplete.value)
    }

    @Test
    fun upgradeFromBuildBeforeAccountsKeepsDeviceSettings() {
        val map = MapStore(
            mutableMapOf(
                "player_name" to "Ana",
                "skill_level" to "Intermediate",
                "equipment_budget" to "Balanced",
                "audio_enabled" to false,
                "dark_mode" to true,
                "text_scale" to 1.2f,
                "high_contrast_enabled" to true,
                "practice_reminders_enabled" to true
            )
        )
        val settings = loaded(map)
        assertEquals("Ana", settings.playerName.value)
        assertEquals("Intermediate", settings.skillLevel.value)
        assertEquals("Balanced", settings.equipmentBudget.value)
        assertFalse(settings.audioEnabled.value)
        assertTrue(settings.onboardingComplete.value, "old builds treated a saved skill level as onboarded")
        assertEquals(ThemeMode.DARK, settings.themeMode.value)
        assertEquals(1.2f, settings.textScale.value, "oldest key name still migrates")
        assertTrue(settings.highContrastMode.value)
        assertTrue(settings.remindersEnabled.value)
        assertFalse(map.hasKey("text_scale"), "old key names removed")
        assertFalse(map.hasKey("practice_reminders_enabled"))
    }

    @Test
    fun progressRangePersistsAndTravelsInBackups() {
        val map = MapStore()
        val settings = loaded(map)
        assertEquals(ProgressRange.LAST_12_WEEKS, settings.progressRange.value)
        settings.setProgressRange(ProgressRange.ALL_TIME)
        assertEquals(ProgressRange.ALL_TIME, loaded(map).progressRange.value)
        assertEquals("ALL_TIME", settings.backupSettings().progressRange)

        val other = loaded()
        other.restoreBackupSettings(BackupSettings(progressRange = "LAST_4_WEEKS"))
        assertEquals(ProgressRange.LAST_4_WEEKS, other.progressRange.value)
        other.restoreBackupSettings(BackupSettings(progressRange = null))
        assertEquals(ProgressRange.LAST_4_WEEKS, other.progressRange.value, "older backups leave it alone")
        map.values["progress_range"] = "BOGUS"
        assertEquals(ProgressRange.LAST_12_WEEKS, loaded(map).progressRange.value)
    }

    @Test
    fun newPlayersStartWithSpokenCorners() {
        val map = MapStore()
        val settings = loaded(map)
        settings.completeOnboarding(" Ana ", "Intermediate", spokenCalls = true)
        val restarted = loaded(map)
        assertEquals("Ana", restarted.playerName.value)
        assertEquals("Intermediate", restarted.skillLevel.value)
        assertTrue(restarted.onboardingComplete.value)
        assertEquals(CueStyle.CORNER_NAMES, restarted.drillCues.value.cueStyle)

        val silentPhone = loaded().apply { completeOnboarding("", "Beginner", spokenCalls = false) }
        assertEquals(CueStyle.BEEP, silentPhone.drillCues.value.cueStyle, "no spoken calls on this phone")
    }

    @Test
    fun playersFromBeforeKeepTheirCueStyle() {
        // Used the app before cue styles were stored: beeps, as always.
        val upgraded = loaded(MapStore(mutableMapOf("skill_level" to "Advanced", "onboarding_complete" to true)))
        assertEquals(CueStyle.BEEP, upgraded.drillCues.value.cueStyle)
        // A restored or earlier choice outlives another run through onboarding; a reset starts again.
        val chosen = loaded().apply { setDrillCues(DrillCueSettings(cueStyle = CueStyle.NUMBERS)) }
        chosen.completeOnboarding("Ana", "Beginner", spokenCalls = true)
        assertEquals(CueStyle.NUMBERS, chosen.drillCues.value.cueStyle)
        chosen.resetAll()
        chosen.completeOnboarding("Ana", "Beginner", spokenCalls = true)
        assertEquals(CueStyle.CORNER_NAMES, chosen.drillCues.value.cueStyle)
    }

    @Test
    fun drillCueSettingsPersistClampAndReset() {
        val map = MapStore()
        val settings = loaded(map)
        assertEquals(DrillCueSettings(), settings.drillCues.value)
        assertEquals(CueStyle.BEEP, settings.drillCues.value.cueStyle, "drills sound as before until changed")
        val chosen = DrillCueSettings(
            CueStyle.NUMBERS, true, true, 300, false, false, true, true, Handedness.LEFT, CornerLabels.FOREHAND_BACKHAND,
            markFakes = true, countdownSeconds = 8
        )
        settings.setDrillCues(chosen)
        assertEquals(chosen, loaded(map).drillCues.value)
        settings.setDrillCues(chosen.copy(splitStepLeadMillis = 5_000, countdownSeconds = 60))
        assertEquals(400, loaded(map).drillCues.value.splitStepLeadMillis)
        assertEquals(10, loaded(map).drillCues.value.countdownSeconds)
        settings.setDrillCues(chosen.copy(countdownSeconds = 0))
        assertEquals(3, loaded(map).drillCues.value.countdownSeconds)
        assertEquals(3, chosen.resumeCountdownSeconds, "shorter after a pause")
        map.values["drill_cue_style"] = "BOGUS"
        assertEquals(CueStyle.BEEP, loaded(map).drillCues.value.cueStyle)
        settings.resetAll()
        assertEquals(DrillCueSettings(), settings.drillCues.value)
    }

    @Test
    fun drillCueSettingsTravelInBackupsAndOlderOnesLeaveThemAlone() {
        val chosen = DrillCueSettings(
            CueStyle.CORNER_NAMES, true, true, 350, false, false, true, true, Handedness.LEFT, CornerLabels.FOREHAND_BACKHAND,
            markFakes = true, countdownSeconds = 8
        )
        val settings = loaded().also { it.setDrillCues(chosen) }
        // Through the real settings.json text, not just the object.
        val json = AutoBackupFormat.encode(settings.backupSettings())
        val decoded = BackupFormat.json.decodeFromString(BackupSettings.serializer(), json)
        val other = loaded().also { it.restoreBackupSettings(decoded) }
        assertEquals(chosen, other.drillCues.value)

        val old = BackupFormat.json.decodeFromString(BackupSettings.serializer(), """{"playerName":"Ana","matchPrompts":true}""")
        other.restoreBackupSettings(old)
        assertEquals("Ana", other.playerName.value)
        assertEquals(chosen, other.drillCues.value, "a format-2 snapshot has no drill call settings")
    }

    @Test
    fun theWeeklyGoalPersistsStaysInAWeekAndTravelsInBackups() {
        val map = MapStore()
        val settings = loaded(map)
        assertEquals(3, settings.weeklyGoalDays.value)
        settings.setWeeklyGoalDays(5)
        assertEquals(5, loaded(map).weeklyGoalDays.value)
        val other = loaded().also { it.restoreBackupSettings(settings.backupSettings()) }
        assertEquals(5, other.weeklyGoalDays.value)
        other.restoreBackupSettings(BackupSettings(playerName = "Ana"))
        assertEquals(5, other.weeklyGoalDays.value, "older backups have no goal")
        settings.setWeeklyGoalDays(9)
        assertEquals(7, loaded(map).weeklyGoalDays.value)
        map.values["weekly_goal_days"] = "0"
        assertEquals(1, loaded(map).weeklyGoalDays.value)
        settings.resetAll()
        assertEquals(3, settings.weeklyGoalDays.value)
    }
}
