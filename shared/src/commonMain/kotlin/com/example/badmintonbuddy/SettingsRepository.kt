package com.example.badmintonbuddy

import com.russhwolf.settings.Settings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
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
 * App settings for the single on-device profile (there are no accounts):
 * - Profile: player name, skill level, weekly goal, onboarding, equipment budget, footwork audio cues.
 * - Display: theme (system, light or dark), high contrast, text size.
 * - Daily practice reminders.
 *
 * Upgrades: builds with accounts stored settings under `account.<email>.<key>`, and older builds
 * used a few other key names. The first time this store opens it moves one profile's values to the
 * plain keys and removes the rest (see [migrateToSingleProfile]), so a returning player keeps their
 * name, level, onboarding and display settings without signing in.
 */
open class SettingsStore internal constructor(
    private val store: KeyValueStore
) {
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

    private val _themeMode = MutableStateFlow(ThemeMode.SYSTEM)
    val themeMode: StateFlow<ThemeMode> = _themeMode.asStateFlow()

    private val _highContrastMode = MutableStateFlow(false)
    val highContrastMode: StateFlow<Boolean> = _highContrastMode.asStateFlow()

    private val _textScale = MutableStateFlow(DEFAULT_TEXT_SCALE)
    val textScale: StateFlow<Float> = _textScale.asStateFlow()

    /** Voice scoring: speak the new score after each command (default on). */
    private val _voiceConfirmationsSpoken = MutableStateFlow(true)
    val voiceConfirmationsSpoken: StateFlow<Boolean> = _voiceConfirmationsSpoken.asStateFlow()

    /** Progress screen range (a [ProgressRange] name). Travels in backups. */
    private val _progressRange = MutableStateFlow(ProgressRange.DEFAULT)
    val progressRange: StateFlow<ProgressRange> = _progressRange.asStateFlow()

    fun setProgressRange(range: ProgressRange) {
        store.putString(KEY_PROGRESS_RANGE, range.name)
        _progressRange.value = range
    }

    /**
     * Scoreboard settings last used (format, points, best-of, singles/doubles). New installs start on
     * BWF 3×15; a phone upgraded from a build without formats keeps 3×21, the old default.
     */
    private val _scoreConfig = MutableStateFlow(ScoringFormat.DEFAULT.preset()!!)
    val scoreConfig: StateFlow<ScoreConfig> = _scoreConfig.asStateFlow()

    fun setScoreConfig(config: ScoreConfig) {
        store.putString(KEY_SCORE_CONFIG, ScoreConfigCodec.encode(config))
        _scoreConfig.value = config
    }

    /** Upgraded phones see a one-time tip about 3×15 on the scoreboard until it's dismissed. */
    private val _scoringFormatTipPending = MutableStateFlow(false)
    val scoringFormatTipPending: StateFlow<Boolean> = _scoringFormatTipPending.asStateFlow()

    fun dismissScoringFormatTip() {
        store.putBoolean(KEY_FORMAT_TIP_PENDING, false)
        _scoringFormatTipPending.value = false
    }

    /** "Interval and end-change prompts" on the scoreboard (default on). Travels in backups. */
    private val _matchPromptsEnabled = MutableStateFlow(true)
    val matchPromptsEnabled: StateFlow<Boolean> = _matchPromptsEnabled.asStateFlow()

    fun setMatchPromptsEnabled(enabled: Boolean) {
        store.putBoolean(KEY_MATCH_PROMPTS, enabled)
        _matchPromptsEnabled.value = enabled
    }

    /** Days a week the player means to train (see [WeeklyGoal]). Travels in backups. */
    private val _weeklyGoalDays = MutableStateFlow(WeeklyGoal.DEFAULT_DAYS)
    val weeklyGoalDays: StateFlow<Int> = _weeklyGoalDays.asStateFlow()

    fun setWeeklyGoalDays(days: Int) {
        val valid = days.coerceIn(WeeklyGoal.DAYS)
        store.putString(KEY_WEEKLY_GOAL, valid.toString())
        _weeklyGoalDays.value = valid
    }

    /** Spoken calls, split-step tick, music ducking, screen and group mode for footwork drills. */
    private val _drillCues = MutableStateFlow(DrillCueSettings())
    val drillCues: StateFlow<DrillCueSettings> = _drillCues.asStateFlow()

    fun setDrillCues(settings: DrillCueSettings) {
        val valid = settings.validated()
        store.putString(KEY_CUE_STYLE, valid.cueStyle.name)
        store.putBoolean(KEY_EAR_PANNING, valid.earPanning)
        store.putBoolean(KEY_SPLIT_STEP, valid.splitStepEnabled)
        store.putString(KEY_SPLIT_STEP_LEAD, valid.splitStepLeadMillis.toString())
        store.putBoolean(KEY_LOWER_MUSIC, valid.lowerMusic)
        store.putBoolean(KEY_DRILL_SCREEN_ON, valid.keepScreenOn)
        store.putBoolean(KEY_GROUP_MODE, valid.groupMode)
        store.putBoolean(KEY_CALL_SHOTS, valid.callShots)
        store.putString(KEY_HANDEDNESS, valid.handedness.name)
        store.putString(KEY_CORNER_LABELS, valid.cornerLabels.name)
        store.putBoolean(KEY_MARK_FAKES, valid.markFakes)
        store.putString(KEY_COUNTDOWN, valid.countdownSeconds.toString())
        _drillCues.value = valid
    }

    private fun loadDrillCues(): DrillCueSettings {
        val defaults = DrillCueSettings()
        return DrillCueSettings(
            cueStyle = CueStyle.fromName(store.getString(KEY_CUE_STYLE)),
            earPanning = store.getBoolean(KEY_EAR_PANNING) ?: defaults.earPanning,
            splitStepEnabled = store.getBoolean(KEY_SPLIT_STEP) ?: defaults.splitStepEnabled,
            splitStepLeadMillis = store.getString(KEY_SPLIT_STEP_LEAD)?.toLongOrNull() ?: defaults.splitStepLeadMillis,
            lowerMusic = store.getBoolean(KEY_LOWER_MUSIC) ?: defaults.lowerMusic,
            keepScreenOn = store.getBoolean(KEY_DRILL_SCREEN_ON) ?: defaults.keepScreenOn,
            groupMode = store.getBoolean(KEY_GROUP_MODE) ?: defaults.groupMode,
            callShots = store.getBoolean(KEY_CALL_SHOTS) ?: defaults.callShots,
            handedness = Handedness.fromName(store.getString(KEY_HANDEDNESS)),
            cornerLabels = CornerLabels.fromName(store.getString(KEY_CORNER_LABELS)),
            markFakes = store.getBoolean(KEY_MARK_FAKES) ?: defaults.markFakes,
            countdownSeconds = store.getString(KEY_COUNTDOWN)?.toIntOrNull() ?: defaults.countdownSeconds
        ).validated()
    }

    /** When the last backup finished on this phone; null = never. Not included in backups. */
    private val _lastBackupMillis = MutableStateFlow<Long?>(null)
    val lastBackupMillis: StateFlow<Long?> = _lastBackupMillis.asStateFlow()

    fun setLastBackupMillis(millis: Long) {
        store.putString(KEY_LAST_BACKUP, millis.toString())
        _lastBackupMillis.value = millis
    }

    /** The settings that travel in a backup. */
    fun backupSettings() = BackupSettings(
        playerName = playerName.value,
        skillLevel = skillLevel.value,
        equipmentBudget = equipmentBudget.value,
        audioEnabled = audioEnabled.value,
        remindersEnabled = remindersEnabled.value,
        darkModeEnabled = themeMode.value == ThemeMode.DARK,
        theme = themeMode.value.name,
        highContrastMode = highContrastMode.value,
        textScale = textScale.value,
        voiceConfirmationsSpoken = voiceConfirmationsSpoken.value,
        progressRange = progressRange.value.name,
        matchPrompts = matchPromptsEnabled.value,
        weeklyGoalDays = weeklyGoalDays.value,
        drillCueStyle = drillCues.value.cueStyle.name,
        drillEarPanning = drillCues.value.earPanning,
        drillSplitStep = drillCues.value.splitStepEnabled,
        drillSplitStepLeadMillis = drillCues.value.splitStepLeadMillis,
        drillLowerMusic = drillCues.value.lowerMusic,
        drillKeepScreenOn = drillCues.value.keepScreenOn,
        drillGroupMode = drillCues.value.groupMode,
        drillCallShots = drillCues.value.callShots,
        drillHandedness = drillCues.value.handedness.name,
        drillCornerLabels = drillCues.value.cornerLabels.name,
        drillMarkFakes = drillCues.value.markFakes,
        drillCountdownSeconds = drillCues.value.countdownSeconds
    )

    /** Emits after any setting that travels in a backup (or onboarding) changes; not on collection. */
    fun backedUpChanges(): Flow<Unit> = merge(
        playerName.drop(1), skillLevel.drop(1), equipmentBudget.drop(1), audioEnabled.drop(1),
        remindersEnabled.drop(1), themeMode.drop(1), highContrastMode.drop(1), textScale.drop(1),
        voiceConfirmationsSpoken.drop(1), onboardingComplete.drop(1), progressRange.drop(1),
        matchPromptsEnabled.drop(1), drillCues.drop(1), weeklyGoalDays.drop(1)
    ).map { }

    /** Applies restored settings through the normal setters (so they are validated); null fields are left alone. */
    fun restoreBackupSettings(settings: BackupSettings) {
        settings.playerName?.let(::setPlayerName)
        settings.skillLevel?.let(::setSkillLevel)
        settings.equipmentBudget?.let(::setEquipmentBudget)
        settings.audioEnabled?.let(::setAudioEnabled)
        // Backups from before the System choice only say whether the dark mode switch was on.
        val theme = ThemeMode.fromName(settings.theme)
            ?: settings.darkModeEnabled?.let { if (it) ThemeMode.DARK else ThemeMode.SYSTEM }
        theme?.let(::setThemeMode)
        settings.highContrastMode?.let(::setHighContrastMode)
        settings.textScale?.let(::setTextScale)
        settings.voiceConfirmationsSpoken?.let(::setVoiceConfirmationsSpoken)
        settings.progressRange?.let { setProgressRange(ProgressRange.fromName(it)) }
        settings.matchPrompts?.let(::setMatchPromptsEnabled)
        settings.weeklyGoalDays?.let(::setWeeklyGoalDays)
        val cues = drillCues.value
        val restoredCues = DrillCueSettings(
            cueStyle = settings.drillCueStyle?.let(CueStyle::fromName) ?: cues.cueStyle,
            earPanning = settings.drillEarPanning ?: cues.earPanning,
            splitStepEnabled = settings.drillSplitStep ?: cues.splitStepEnabled,
            splitStepLeadMillis = settings.drillSplitStepLeadMillis ?: cues.splitStepLeadMillis,
            lowerMusic = settings.drillLowerMusic ?: cues.lowerMusic,
            keepScreenOn = settings.drillKeepScreenOn ?: cues.keepScreenOn,
            groupMode = settings.drillGroupMode ?: cues.groupMode,
            callShots = settings.drillCallShots ?: cues.callShots,
            handedness = settings.drillHandedness?.let(Handedness::fromName) ?: cues.handedness,
            cornerLabels = settings.drillCornerLabels?.let(CornerLabels::fromName) ?: cues.cornerLabels,
            markFakes = settings.drillMarkFakes ?: cues.markFakes,
            countdownSeconds = settings.drillCountdownSeconds ?: cues.countdownSeconds
        )
        if (restoredCues != cues) setDrillCues(restoredCues)
        settings.remindersEnabled?.let { if (it != remindersEnabled.value) setRemindersEnabled(it) }
    }

    /** Reads every setting from storage (migrating older layouts first) and applies the reminder schedule. */
    fun load() {
        // Anything stored means the app ran before; an empty store is a new install (or a reset).
        val existingInstall = store.keys.isNotEmpty()
        migrateToSingleProfile()
        loadScoringFormat(existingInstall)
        _playerName.value = store.getString(KEY_PLAYER_NAME) ?: DEFAULT_PLAYER_NAME
        _skillLevel.value = store.getString(KEY_SKILL_LEVEL)?.takeIf { it in SKILL_LEVELS } ?: SKILL_BEGINNER
        _onboardingComplete.value = store.getBoolean(KEY_ONBOARDING_COMPLETE) ?: false
        _equipmentBudget.value = store.getString(KEY_EQUIPMENT_BUDGET)?.takeIf { it in BUDGETS } ?: DEFAULT_BUDGET
        _audioEnabled.value = store.getBoolean(KEY_AUDIO_ENABLED) ?: true
        _themeMode.value = when (store.getBoolean(KEY_DARK_MODE)) {
            true -> ThemeMode.DARK
            false -> ThemeMode.LIGHT
            null -> ThemeMode.SYSTEM
        }
        _highContrastMode.value = store.getBoolean(KEY_HIGH_CONTRAST) ?: false
        _textScale.value = (store.getFloat(KEY_TEXT_SCALE) ?: DEFAULT_TEXT_SCALE).coerceIn(MIN_TEXT_SCALE, MAX_TEXT_SCALE)
        _voiceConfirmationsSpoken.value = store.getBoolean(KEY_VOICE_CONFIRMATIONS) ?: true
        _progressRange.value = ProgressRange.fromName(store.getString(KEY_PROGRESS_RANGE))
        _matchPromptsEnabled.value = store.getBoolean(KEY_MATCH_PROMPTS) ?: true
        _weeklyGoalDays.value = store.getString(KEY_WEEKLY_GOAL)?.toIntOrNull()?.coerceIn(WeeklyGoal.DAYS) ?: WeeklyGoal.DEFAULT_DAYS
        _drillCues.value = loadDrillCues()
        _lastBackupMillis.value = store.getString(KEY_LAST_BACKUP)?.toLongOrNull()
        val reminders = store.getBoolean(KEY_REMINDERS_ENABLED) ?: false
        _remindersEnabled.value = reminders
        applyReminderSchedule(reminders)
    }

    /**
     * Erases every stored setting ("Reset all app data"): values return to defaults, onboarding
     * shows again and reminders are turned off.
     */
    fun resetAll() {
        store.keys.forEach(store::remove)
        load()
    }

    fun setPlayerName(name: String) {
        val safeName = name.trim().take(40)
        store.putString(KEY_PLAYER_NAME, safeName)
        _playerName.value = safeName
    }

    /**
     * Ends the first launch with what the player entered. New players start on spoken corner names where
     * [spokenCalls] exist, because the phone belongs in a pocket, where the arrow can't be seen. A cue style
     * that is already stored is kept, so nothing changes for anyone who has used the app before.
     */
    fun completeOnboarding(name: String, skillLevel: String, spokenCalls: Boolean) {
        setPlayerName(name)
        setSkillLevel(skillLevel)
        if (spokenCalls && !store.hasKey(KEY_CUE_STYLE)) setDrillCues(drillCues.value.copy(cueStyle = CueStyle.CORNER_NAMES))
        setOnboardingComplete(true)
    }

    fun setOnboardingComplete(complete: Boolean) {
        store.putBoolean(KEY_ONBOARDING_COMPLETE, complete)
        _onboardingComplete.value = complete
    }

    fun setSkillLevel(level: String) {
        val validLevel = level.takeIf { it in SKILL_LEVELS } ?: SKILL_BEGINNER
        store.putString(KEY_SKILL_LEVEL, validLevel)
        _skillLevel.value = validLevel
    }

    fun setEquipmentBudget(budget: String) {
        val validBudget = budget.takeIf { it in BUDGETS } ?: DEFAULT_BUDGET
        store.putString(KEY_EQUIPMENT_BUDGET, validBudget)
        _equipmentBudget.value = validBudget
    }

    fun setAudioEnabled(enabled: Boolean) {
        store.putBoolean(KEY_AUDIO_ENABLED, enabled)
        _audioEnabled.value = enabled
    }

    fun setRemindersEnabled(enabled: Boolean) {
        store.putBoolean(KEY_REMINDERS_ENABLED, enabled)
        _remindersEnabled.value = enabled
        if (enabled) requestReminderPermission()
        applyReminderSchedule(enabled)
    }

    /** Stored where the old dark mode switch was, so an earlier choice carries over. Nothing stored is System. */
    fun setThemeMode(mode: ThemeMode) {
        if (mode == ThemeMode.SYSTEM) store.remove(KEY_DARK_MODE) else store.putBoolean(KEY_DARK_MODE, mode == ThemeMode.DARK)
        _themeMode.value = mode
    }

    fun setHighContrastMode(enabled: Boolean) {
        store.putBoolean(KEY_HIGH_CONTRAST, enabled)
        _highContrastMode.value = enabled
    }

    fun setTextScale(scale: Float) {
        val clamped = scale.coerceIn(MIN_TEXT_SCALE, MAX_TEXT_SCALE)
        store.putFloat(KEY_TEXT_SCALE, clamped)
        _textScale.value = clamped
    }

    /** Applies a text size immediately without saving it (while the slider is dragged); [setTextScale] saves. */
    fun previewTextScale(scale: Float) {
        _textScale.value = scale.coerceIn(MIN_TEXT_SCALE, MAX_TEXT_SCALE)
    }

    fun setVoiceConfirmationsSpoken(enabled: Boolean) {
        store.putBoolean(KEY_VOICE_CONFIRMATIONS, enabled)
        _voiceConfirmationsSpoken.value = enabled
    }

    /**
     * The first time a build with scoring formats runs, it records the starting format: 3×15 on a new
     * install; on an upgrade, 3×21 (every match started on it before) plus the one-time 3×15 tip.
     */
    private fun loadScoringFormat(existingInstall: Boolean) {
        val stored = ScoreConfigCodec.decode(store.getString(KEY_SCORE_CONFIG))
        val config = stored ?: if (existingInstall) ScoreConfig.CLASSIC_21 else ScoringFormat.DEFAULT.preset()!!
        if (stored == null) {
            store.putString(KEY_SCORE_CONFIG, ScoreConfigCodec.encode(config))
            store.putBoolean(KEY_FORMAT_TIP_PENDING, existingInstall)
        }
        _scoreConfig.value = config
        _scoringFormatTipPending.value = store.getBoolean(KEY_FORMAT_TIP_PENDING) ?: false
    }

    /** Turns the device's daily reminder schedule on or off; overridden by the app-wide instance. */
    protected open fun scheduleReminders(enabled: Boolean) {}

    /** Asks for notification permission when reminders are turned on. */
    protected open fun requestReminderPermission() {}

    private fun applyReminderSchedule(enabled: Boolean) {
        if (appliedReminders == enabled) return
        appliedReminders = enabled
        scheduleReminders(enabled)
    }

    /**
     * One-time move to the single-profile layout. The profile that is kept, in order:
     * 1. `account.local.*`, written by the earlier no-accounts build;
     * 2. the only saved account, or (with several) an onboarded one, picked alphabetically;
     * 3. device-wide values from builds before accounts, including their older key names.
     * Values from (1)/(2) win over (3). Afterwards no `account.*` or old-name keys remain.
     */
    private fun migrateToSingleProfile() {
        if (store.getBoolean(KEY_SINGLE_PROFILE) == true) return

        val accountKeys = store.keys.filter { it.startsWith(ACCOUNT_PREFIX) }
        val accounts = accountKeys
            .map { it.removePrefix(ACCOUNT_PREFIX).substringBeforeLast('.') }
            .distinct()
            .sorted()
        val source = when {
            LOCAL_PROFILE in accounts -> LOCAL_PROFILE
            accounts.size <= 1 -> accounts.firstOrNull()
            else -> accounts.firstOrNull { store.getBoolean(accountKey(it, KEY_ONBOARDING_COMPLETE)) == true }
                ?: accounts.first()
        }

        // Builds before accounts treated a saved skill level as "onboarded".
        val legacyOnboarded = store.getBoolean(KEY_ONBOARDING_COMPLETE) ?: store.hasKey(KEY_SKILL_LEVEL)

        fun <T : Any> adopt(key: String, read: (String) -> T?, write: (String, T) -> Unit) {
            val value = source?.let { read(accountKey(it, key)) }
                ?: legacyKeysFor(key).firstNotNullOfOrNull(read)
                ?: return
            write(key, value)
        }
        STRING_KEYS.forEach { adopt(it, store::getString, store::putString) }
        BOOLEAN_KEYS.forEach { adopt(it, store::getBoolean, store::putBoolean) }
        adopt(KEY_TEXT_SCALE, store::getFloat, store::putFloat)

        val onboarded = source?.let { store.getBoolean(accountKey(it, KEY_ONBOARDING_COMPLETE)) } ?: legacyOnboarded
        if (onboarded) store.putBoolean(KEY_ONBOARDING_COMPLETE, true)

        accountKeys.forEach(store::remove)
        OLD_KEY_NAMES.forEach(store::remove)
        store.putBoolean(KEY_SINGLE_PROFILE, true)
    }

    companion object {
        const val SKILL_BEGINNER = "Beginner"
        val SKILL_LEVELS = listOf(SKILL_BEGINNER, "Intermediate", "Advanced")

        const val DEFAULT_PLAYER_NAME = "Player"
        private const val DEFAULT_BUDGET = "Value"
        private val BUDGETS = listOf("Value", "Balanced", "Premium")
        private const val DEFAULT_TEXT_SCALE = 1.0f
        const val MIN_TEXT_SCALE = 0.8f
        const val MAX_TEXT_SCALE = 2.0f

        /** Slider stops from MIN to MAX in 0.2 steps: 0.8, 1.0 … 2.0 (1.0 is a stop). */
        const val TEXT_SCALE_STOPS = 7

        private const val KEY_SKILL_LEVEL = "skill_level"
        private const val KEY_AUDIO_ENABLED = "audio_enabled"
        private const val KEY_PLAYER_NAME = "player_name"
        private const val KEY_ONBOARDING_COMPLETE = "onboarding_complete"
        private const val KEY_EQUIPMENT_BUDGET = "equipment_budget"
        private const val KEY_REMINDERS_ENABLED = "reminders_enabled"
        private const val KEY_DARK_MODE = "dark_mode"
        private const val KEY_HIGH_CONTRAST = "high_contrast_mode"
        private const val KEY_TEXT_SCALE = "text_scale_factor"
        private const val KEY_SINGLE_PROFILE = "single_profile_settings"
        private const val KEY_VOICE_CONFIRMATIONS = "voice_spoken_confirmations"
        private const val KEY_LAST_BACKUP = "last_backup_millis"
        private const val KEY_PROGRESS_RANGE = "progress_range"
        private const val KEY_SCORE_CONFIG = "score_config"
        private const val KEY_FORMAT_TIP_PENDING = "scoring_format_tip_pending"
        private const val KEY_MATCH_PROMPTS = "match_prompts_enabled"
        private const val KEY_WEEKLY_GOAL = "weekly_goal_days"
        private const val KEY_CUE_STYLE = "drill_cue_style"
        private const val KEY_EAR_PANNING = "drill_ear_panning"
        private const val KEY_SPLIT_STEP = "drill_split_step"
        private const val KEY_SPLIT_STEP_LEAD = "drill_split_step_lead_ms"
        private const val KEY_LOWER_MUSIC = "drill_lower_music"
        private const val KEY_DRILL_SCREEN_ON = "drill_keep_screen_on"
        private const val KEY_GROUP_MODE = "drill_group_mode"
        private const val KEY_CALL_SHOTS = "drill_call_shots"
        private const val KEY_HANDEDNESS = "handedness"
        private const val KEY_CORNER_LABELS = "corner_labels"
        private const val KEY_MARK_FAKES = "drill_mark_fakes"
        private const val KEY_COUNTDOWN = "drill_countdown_seconds"

        private val STRING_KEYS = listOf(KEY_PLAYER_NAME, KEY_SKILL_LEVEL, KEY_EQUIPMENT_BUDGET)
        private val BOOLEAN_KEYS = listOf(KEY_AUDIO_ENABLED, KEY_DARK_MODE, KEY_HIGH_CONTRAST, KEY_REMINDERS_ENABLED)

        /** Prefix of the per-account keys written by builds that had accounts. */
        private const val ACCOUNT_PREFIX = "account."
        /** Owner the earlier no-accounts build stored its single profile under. */
        private const val LOCAL_PROFILE = "local"

        private fun accountKey(owner: String, key: String) = "$ACCOUNT_PREFIX$owner.$key"

        /** Device-wide names used by builds before accounts, newest first. */
        private fun legacyKeysFor(key: String): List<String> = when (key) {
            KEY_REMINDERS_ENABLED -> listOf(KEY_REMINDERS_ENABLED, "practice_reminders_enabled")
            KEY_HIGH_CONTRAST -> listOf(KEY_HIGH_CONTRAST, "high_contrast_enabled")
            KEY_TEXT_SCALE -> listOf(KEY_TEXT_SCALE, "text_scale")
            else -> listOf(key)
        }

        private val OLD_KEY_NAMES = listOf("practice_reminders_enabled", "high_contrast_enabled", "text_scale")
    }
}

/** App-wide settings for this device. */
object SettingsRepository : SettingsStore(PlatformKeyValueStore(Settings())) {
    const val SKILL_BEGINNER = SettingsStore.SKILL_BEGINNER
    val SKILL_LEVELS = SettingsStore.SKILL_LEVELS

    init {
        load()
    }

    override fun scheduleReminders(enabled: Boolean) {
        ReminderScheduler.setDailyReminderEnabled(enabled = enabled)
    }

    override fun requestReminderPermission() {
        NotificationPermissionHelper.requestPermissionIfNeeded()
    }
}
