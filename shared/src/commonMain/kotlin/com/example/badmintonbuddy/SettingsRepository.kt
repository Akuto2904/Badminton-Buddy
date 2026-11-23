package com.example.badmintonbuddy

import com.russhwolf.settings.Settings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Minimal key-value surface over platform preferences, so settings logic is testable in commonTest. */
internal interface KeyValueStore {
    val keys: Set<String>
    fun hasKey(key: String): Boolean
    fun getString(key: String): String?
    fun getBoolean(key: String): Boolean?
    fun getFloat(key: String): Float?
    fun putString(key: String, value: String)
    fun putBoolean(key: String, value: Boolean)
    fun putFloat(key: String, value: Float)
    fun remove(key: String)
}

private class PlatformKeyValueStore(private val settings: Settings) : KeyValueStore {
    override val keys: Set<String> get() = settings.keys
    override fun hasKey(key: String) = settings.hasKey(key)
    override fun getString(key: String) = settings.getStringOrNull(key)
    override fun getBoolean(key: String) = settings.getBooleanOrNull(key)
    override fun getFloat(key: String) = settings.getFloatOrNull(key)
    override fun putString(key: String, value: String) = settings.putString(key, value)
    override fun putBoolean(key: String, value: Boolean) = settings.putBoolean(key, value)
    override fun putFloat(key: String, value: Float) = settings.putFloat(key, value)
    override fun remove(key: String) = settings.remove(key)
}

/**
 * App settings. Every setting is per account, stored under `account.<email>.<key>` and swapped in
 * whenever the signed-in account changes:
 * - Profile: player name, skill level, onboarding, equipment budget, footwork audio cues.
 * - Display: dark mode, high contrast, text size.
 * - Daily practice reminders.
 *
 * While signed out, profile settings read as defaults and nothing is persisted. Display settings
 * and the reminder schedule follow the last signed-in account ([lastAccount]): the sign-in screen
 * stays readable for someone who needs large text or high contrast, and the device's single
 * reminder schedule reflects the account that last used the app.
 *
 * Values saved before settings were per-account belong to the device's original account
 * ([legacyOwner]) and move under its keys the first time it signs in; other accounts start fresh.
 */
open class SettingsStore internal constructor(
    private val store: KeyValueStore,
    private val legacyOwner: () -> String?,
    private val lastAccount: () -> String? = { null }
) {
    private var accountEmail: String? = null
    private var appliedReminders: Boolean? = null

    // ---------- profile ----------

    private val _playerName = MutableStateFlow(DEFAULT_PLAYER_NAME)
    val playerName: StateFlow<String> = _playerName.asStateFlow()

    private val _skillLevel = MutableStateFlow(SKILL_BEGINNER)
    val skillLevel: StateFlow<String> = _skillLevel.asStateFlow()

    private val _onboardingComplete = MutableStateFlow(false)
    val onboardingComplete: StateFlow<Boolean> = _onboardingComplete.asStateFlow()

    private val _equipmentBudget = MutableStateFlow(DEFAULT_BUDGET)
    val equipmentBudget: StateFlow<String> = _equipmentBudget.asStateFlow()

    private val _audioEnabled = MutableStateFlow(true)
    val audioEnabled: StateFlow<Boolean> = _audioEnabled.asStateFlow()

    // ---------- display & reminders ----------

    private val _remindersEnabled = MutableStateFlow(false)
    val remindersEnabled: StateFlow<Boolean> = _remindersEnabled.asStateFlow()

    private val _darkModeEnabled = MutableStateFlow(false)
    val darkModeEnabled: StateFlow<Boolean> = _darkModeEnabled.asStateFlow()

    private val _highContrastMode = MutableStateFlow(false)
    val highContrastMode: StateFlow<Boolean> = _highContrastMode.asStateFlow()

    private val _textScale = MutableStateFlow(DEFAULT_TEXT_SCALE)
    val textScale: StateFlow<Float> = _textScale.asStateFlow()

    /**
     * Loads [email]'s settings (null = signed out). Called synchronously on every sign-in /
     * sign-out, before the UI sees the new account.
     */
    fun bindAccount(email: String?) {
        accountEmail = email
        if (email != null) migrateLegacySettingsIfOwner(email)

        _playerName.value = string(email, KEY_PLAYER_NAME) ?: DEFAULT_PLAYER_NAME
        _skillLevel.value = string(email, KEY_SKILL_LEVEL)?.takeIf { it in SKILL_LEVELS } ?: SKILL_BEGINNER
        _onboardingComplete.value = email != null && (boolean(email, KEY_ONBOARDING_COMPLETE) ?: false)
        _equipmentBudget.value = string(email, KEY_EQUIPMENT_BUDGET)?.takeIf { it in BUDGETS } ?: DEFAULT_BUDGET
        _audioEnabled.value = boolean(email, KEY_AUDIO_ENABLED) ?: true

        val display = email ?: lastAccount()
        _darkModeEnabled.value = boolean(display, KEY_DARK_MODE) ?: false
        _highContrastMode.value = boolean(display, KEY_HIGH_CONTRAST) ?: false
        _textScale.value = (float(display, KEY_TEXT_SCALE) ?: DEFAULT_TEXT_SCALE).coerceIn(MIN_TEXT_SCALE, MAX_TEXT_SCALE)
        val reminders = boolean(display, KEY_REMINDERS_ENABLED) ?: false
        _remindersEnabled.value = reminders
        applyReminderSchedule(reminders)
    }

    /** Removes every setting stored for [email]; used when that account is deleted. */
    fun deleteAccountSettings(email: String) {
        // The sign-out that follows account deletion rebinds; resetting here would briefly show
        // onboarding to the still-signed-in account.
        val prefix = accountPrefix(email)
        store.keys.filter { it.startsWith(prefix) }.forEach(store::remove)
    }

    fun setPlayerName(name: String) {
        val safeName = name.trim().take(40)
        accountEmail?.let { store.putString(accountKey(it, KEY_PLAYER_NAME), safeName) }
        _playerName.value = safeName
    }

    fun setOnboardingComplete(complete: Boolean) {
        accountEmail?.let { store.putBoolean(accountKey(it, KEY_ONBOARDING_COMPLETE), complete) }
        _onboardingComplete.value = complete
    }

    fun setSkillLevel(level: String) {
        val validLevel = level.takeIf { it in SKILL_LEVELS } ?: SKILL_BEGINNER
        accountEmail?.let { store.putString(accountKey(it, KEY_SKILL_LEVEL), validLevel) }
        _skillLevel.value = validLevel
    }

    fun setEquipmentBudget(budget: String) {
        val validBudget = budget.takeIf { it in BUDGETS } ?: DEFAULT_BUDGET
        accountEmail?.let { store.putString(accountKey(it, KEY_EQUIPMENT_BUDGET), validBudget) }
        _equipmentBudget.value = validBudget
    }

    fun setAudioEnabled(enabled: Boolean) {
        accountEmail?.let { store.putBoolean(accountKey(it, KEY_AUDIO_ENABLED), enabled) }
        _audioEnabled.value = enabled
    }

    fun setRemindersEnabled(enabled: Boolean) {
        accountEmail?.let { store.putBoolean(accountKey(it, KEY_REMINDERS_ENABLED), enabled) }
        _remindersEnabled.value = enabled
        if (enabled) requestReminderPermission()
        applyReminderSchedule(enabled)
    }

    fun setDarkModeEnabled(enabled: Boolean) {
        accountEmail?.let { store.putBoolean(accountKey(it, KEY_DARK_MODE), enabled) }
        _darkModeEnabled.value = enabled
    }

    fun setHighContrastMode(enabled: Boolean) {
        accountEmail?.let { store.putBoolean(accountKey(it, KEY_HIGH_CONTRAST), enabled) }
        _highContrastMode.value = enabled
    }

    fun setTextScale(scale: Float) {
        val clamped = scale.coerceIn(MIN_TEXT_SCALE, MAX_TEXT_SCALE)
        accountEmail?.let { store.putFloat(accountKey(it, KEY_TEXT_SCALE), clamped) }
        _textScale.value = clamped
    }

    /** Turns the device's daily reminder schedule on or off; overridden by the app-wide instance. */
    protected open fun scheduleReminders(enabled: Boolean) {}

    /** Asks for notification permission when an account turns reminders on. */
    protected open fun requestReminderPermission() {}

    private fun applyReminderSchedule(enabled: Boolean) {
        if (appliedReminders == enabled) return
        appliedReminders = enabled
        scheduleReminders(enabled)
    }

    private fun string(email: String?, key: String) = value(email, key, store::getString)
    private fun boolean(email: String?, key: String) = value(email, key, store::getBoolean)
    private fun float(email: String?, key: String) = value(email, key, store::getFloat)

    /**
     * [email]'s value for [key]. Until the original account's first sign-in migrates them, its
     * values still live under the old device-wide keys, so those are read for that account only.
     */
    private fun <T> value(email: String?, key: String, read: (String) -> T?): T? {
        if (email == null) return null
        read(accountKey(email, key))?.let { return it }
        if (email != legacyOwner() || store.getBoolean(accountKey(email, KEY_MIGRATED)) == true) return null
        return legacyKeysFor(key).firstNotNullOfOrNull(read)
    }

    /** Moves pre-per-account (device-wide) values under the original account's keys, once. */
    private fun migrateLegacySettingsIfOwner(email: String) {
        if (email != legacyOwner()) return
        val migratedKey = accountKey(email, KEY_MIGRATED)
        if (store.getBoolean(migratedKey) == true) return
        listOf(KEY_PLAYER_NAME, KEY_SKILL_LEVEL, KEY_EQUIPMENT_BUDGET).forEach { key ->
            if (!store.hasKey(accountKey(email, key))) string(email, key)?.let { store.putString(accountKey(email, key), it) }
        }
        listOf(KEY_AUDIO_ENABLED, KEY_DARK_MODE, KEY_HIGH_CONTRAST, KEY_REMINDERS_ENABLED).forEach { key ->
            if (!store.hasKey(accountKey(email, key))) boolean(email, key)?.let { store.putBoolean(accountKey(email, key), it) }
        }
        if (!store.hasKey(accountKey(email, KEY_TEXT_SCALE))) {
            float(email, KEY_TEXT_SCALE)?.let { store.putFloat(accountKey(email, KEY_TEXT_SCALE), it) }
        }
        // Older builds treated a saved skill level as "onboarded".
        val onboarded = store.getBoolean(KEY_ONBOARDING_COMPLETE) ?: store.hasKey(KEY_SKILL_LEVEL)
        if (onboarded) store.putBoolean(accountKey(email, KEY_ONBOARDING_COMPLETE), true)
        ALL_LEGACY_KEYS.forEach(store::remove)
        store.putBoolean(migratedKey, true)
    }

    companion object {
        const val SKILL_BEGINNER = "Beginner"
        val SKILL_LEVELS = listOf(SKILL_BEGINNER, "Intermediate", "Advanced")

        private const val DEFAULT_PLAYER_NAME = "Player"
        private const val DEFAULT_BUDGET = "Value"
        private val BUDGETS = listOf("Value", "Balanced", "Premium")
        private const val DEFAULT_TEXT_SCALE = 1.0f
        private const val MIN_TEXT_SCALE = 0.85f
        private const val MAX_TEXT_SCALE = 1.4f

        private const val KEY_SKILL_LEVEL = "skill_level"
        private const val KEY_AUDIO_ENABLED = "audio_enabled"
        private const val KEY_PLAYER_NAME = "player_name"
        private const val KEY_ONBOARDING_COMPLETE = "onboarding_complete"
        private const val KEY_EQUIPMENT_BUDGET = "equipment_budget"
        private const val KEY_REMINDERS_ENABLED = "reminders_enabled"
        private const val KEY_DARK_MODE = "dark_mode"
        private const val KEY_HIGH_CONTRAST = "high_contrast_mode"
        private const val KEY_TEXT_SCALE = "text_scale_factor"
        private const val KEY_MIGRATED = "migrated_from_device"

        /** Device-wide keys used before settings were per-account, newest name first. */
        private fun legacyKeysFor(key: String): List<String> = when (key) {
            KEY_REMINDERS_ENABLED -> listOf(KEY_REMINDERS_ENABLED, "practice_reminders_enabled")
            KEY_HIGH_CONTRAST -> listOf(KEY_HIGH_CONTRAST, "high_contrast_enabled")
            KEY_TEXT_SCALE -> listOf(KEY_TEXT_SCALE, "text_scale")
            else -> listOf(key)
        }

        private val ALL_LEGACY_KEYS = listOf(
            KEY_SKILL_LEVEL, KEY_AUDIO_ENABLED, KEY_PLAYER_NAME, KEY_ONBOARDING_COMPLETE, KEY_EQUIPMENT_BUDGET,
            KEY_DARK_MODE
        ) + legacyKeysFor(KEY_REMINDERS_ENABLED) + legacyKeysFor(KEY_HIGH_CONTRAST) + legacyKeysFor(KEY_TEXT_SCALE)

        private fun accountPrefix(email: String) = "account.$email."
        private fun accountKey(email: String, key: String) = accountPrefix(email) + key
    }
}

/** App-wide settings, bound to the signed-in local account. */
object SettingsRepository : SettingsStore(
    PlatformKeyValueStore(Settings()),
    legacyOwner = { LocalAuthRepository.legacyHistoryOwner },
    lastAccount = { LocalAuthRepository.savedEmail }
) {
    const val SKILL_BEGINNER = SettingsStore.SKILL_BEGINNER
    val SKILL_LEVELS = SettingsStore.SKILL_LEVELS

    init {
        bindAccount(LocalAuthRepository.currentEmail.value)
        LocalAuthRepository.addSessionListener(::bindAccount)
    }

    override fun scheduleReminders(enabled: Boolean) {
        ReminderScheduler.setDailyReminderEnabled(enabled = enabled)
    }

    override fun requestReminderPermission() {
        NotificationPermissionHelper.requestPermissionIfNeeded()
    }
}
