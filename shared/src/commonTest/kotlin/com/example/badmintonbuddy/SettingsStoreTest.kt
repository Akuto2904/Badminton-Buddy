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

    private val ana = "ana@club.com"
    private val ben = "ben@club.com"

    private fun store(map: MapStore = MapStore(), legacyOwner: String? = ana) = SettingsStore(map, legacyOwner = { legacyOwner })

    @Test
    fun profileSettingsAndOnboardingArePerAccount() {
        val map = MapStore()
        val settings = store(map)
        settings.bindAccount(ana)
        settings.setPlayerName("Ana")
        settings.setSkillLevel("Advanced")
        settings.setEquipmentBudget("Premium")
        settings.setAudioEnabled(false)
        settings.setOnboardingComplete(true)

        // A new account on the same device starts fresh and must onboard.
        settings.bindAccount(ben)
        assertEquals("Player", settings.playerName.value)
        assertEquals("Beginner", settings.skillLevel.value)
        assertEquals("Value", settings.equipmentBudget.value)
        assertTrue(settings.audioEnabled.value)
        assertFalse(settings.onboardingComplete.value)
        settings.setPlayerName("Ben")
        settings.setOnboardingComplete(true)

        settings.bindAccount(ana)
        assertEquals("Ana", settings.playerName.value)
        assertEquals("Advanced", settings.skillLevel.value)
        assertEquals("Premium", settings.equipmentBudget.value)
        assertFalse(settings.audioEnabled.value)
        assertTrue(settings.onboardingComplete.value)

        // Persisted: a fresh instance (app restart) reads the same per-account values.
        val restarted = store(map)
        restarted.bindAccount(ben)
        assertEquals("Ben", restarted.playerName.value)
        assertTrue(restarted.onboardingComplete.value)
    }

    @Test
    fun signedOutShowsDefaultsAndPersistsNothing() {
        val map = MapStore()
        val settings = store(map)
        settings.bindAccount(ana)
        settings.setPlayerName("Ana")
        settings.bindAccount(null)
        assertEquals("Player", settings.playerName.value)
        assertFalse(settings.onboardingComplete.value)

        val before = map.values.toMap()
        settings.setPlayerName("Nobody")
        settings.setSkillLevel("Advanced")
        assertEquals(before, map.values.toMap())
    }

    /** Store whose "last signed-in account" and reminder schedule can be observed. */
    class Box(var value: String?)

    private class RecordingStore(map: MapStore, val lastSignedIn: Box = Box(null)) :
        SettingsStore(map, legacyOwner = { "ana@club.com" }, lastAccount = { lastSignedIn.value }) {
        val schedules = mutableListOf<Boolean>()
        var permissionRequests = 0
        override fun scheduleReminders(enabled: Boolean) { schedules += enabled }
        override fun requestReminderPermission() { permissionRequests++ }
    }

    @Test
    fun displaySettingsArePerAccount() {
        val settings = store()
        settings.bindAccount(ana)
        settings.setDarkModeEnabled(true)
        settings.setHighContrastMode(true)
        settings.setTextScale(1.3f)

        settings.bindAccount(ben)
        assertFalse(settings.darkModeEnabled.value)
        assertFalse(settings.highContrastMode.value)
        assertEquals(1.0f, settings.textScale.value)
        settings.setTextScale(0.9f)

        settings.bindAccount(ana)
        assertTrue(settings.darkModeEnabled.value)
        assertTrue(settings.highContrastMode.value)
        assertEquals(1.3f, settings.textScale.value)
    }

    @Test
    fun signInScreenUsesTheLastSignedInAccountsDisplaySettings() {
        val map = MapStore()
        val settings = RecordingStore(map)
        settings.bindAccount(ana)
        settings.setTextScale(1.4f)
        settings.setHighContrastMode(true)

        settings.lastSignedIn.value = ana
        settings.bindAccount(null)
        assertEquals(1.4f, settings.textScale.value, "large text stays on for the sign-in screen")
        assertTrue(settings.highContrastMode.value)
        assertEquals("Player", settings.playerName.value, "profile details are never shown signed out")

        // Signed out, changes aren't written to anyone's settings.
        val before = map.values.toMap()
        settings.setTextScale(0.9f)
        assertEquals(before, map.values.toMap())

        settings.lastSignedIn.value = null
        settings.bindAccount(null)
        assertEquals(1.0f, settings.textScale.value, "no accounts: defaults")
    }

    @Test
    fun remindersArePerAccountAndTheScheduleFollowsTheLastAccount() {
        val settings = RecordingStore(MapStore())
        settings.bindAccount(ana)
        settings.setRemindersEnabled(true)
        assertEquals(1, settings.permissionRequests)

        settings.lastSignedIn.value = ana
        settings.bindAccount(ben)
        assertFalse(settings.remindersEnabled.value)
        settings.lastSignedIn.value = ben
        settings.bindAccount(null)
        settings.bindAccount(ana)
        assertTrue(settings.remindersEnabled.value)
        // Initial off, Ana on, Ben (off), Ana again (on); unchanged rebinds don't reschedule.
        assertEquals(listOf(false, true, false, true), settings.schedules)
        assertEquals(1, settings.permissionRequests, "permission is only requested on the toggle")
    }

    @Test
    fun legacyDeviceSettingsMoveOnlyToTheOriginalAccount() {
        val map = MapStore(
            mutableMapOf(
                "player_name" to "Ana",
                "skill_level" to "Intermediate",
                "equipment_budget" to "Balanced",
                "audio_enabled" to false,
                "dark_mode" to true,
                "text_scale" to 1.2f,
                "practice_reminders_enabled" to true
            )
        )
        val settings = store(map, legacyOwner = ana)

        settings.bindAccount(ben)
        assertEquals("Player", settings.playerName.value, "a newer account never inherits old settings")
        assertFalse(settings.onboardingComplete.value)
        assertFalse(settings.darkModeEnabled.value)
        assertFalse(settings.remindersEnabled.value)

        settings.bindAccount(ana)
        assertEquals("Ana", settings.playerName.value)
        assertEquals("Intermediate", settings.skillLevel.value)
        assertEquals("Balanced", settings.equipmentBudget.value)
        assertFalse(settings.audioEnabled.value)
        assertTrue(settings.onboardingComplete.value, "old builds treated a saved skill level as onboarded")
        assertFalse(map.hasKey("player_name"), "old device-wide copy removed")
        assertTrue(settings.darkModeEnabled.value)
        assertEquals(1.2f, settings.textScale.value, "oldest legacy key name still migrates")
        assertTrue(settings.remindersEnabled.value)
        assertTrue(map.keys.none { !it.startsWith("account.") }, "no device-wide settings remain")

        // Migration runs once: later edits aren't overwritten on the next sign-in.
        settings.setPlayerName("Ana L.")
        settings.bindAccount(ana)
        assertEquals("Ana L.", settings.playerName.value)
    }

    @Test
    fun deletingAnAccountRemovesOnlyItsSettings() {
        val map = MapStore()
        val settings = store(map)
        settings.bindAccount(ana)
        settings.setPlayerName("Ana")
        settings.setOnboardingComplete(true)
        settings.bindAccount(ben)
        settings.setPlayerName("Ben")

        settings.deleteAccountSettings(ana)

        assertTrue(map.keys.none { it.startsWith("account.$ana.") })
        assertEquals("Ben", settings.playerName.value)
        settings.bindAccount(ana)
        assertEquals("Player", settings.playerName.value)
        assertFalse(settings.onboardingComplete.value, "a re-created account onboards again")
    }
}
