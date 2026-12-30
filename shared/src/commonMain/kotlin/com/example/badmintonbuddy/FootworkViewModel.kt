package com.example.badmintonbuddy

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.badmintonbuddy.db.SavedDrillPreset
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

// ============================================================================
// STATE DATA CLASSES
// ============================================================================

/** How a drill is set up. Changed on the Footwork screen and read by [DrillSessionController]. */
data class DrillConfig(
    val goalMode: DrillGoalMode = DrillGoalMode.REPS,
    val targetReps: Int = 20,
    val targetDurationSeconds: Int = 120,
    val totalSets: Int = 1,
    val intervalSeconds: Float = 2.0f,
    val selectedDirections: Set<CourtDirection> = CourtDirection.ALL,

    // Variance Settings
    val movementVarianceEnabled: Boolean = false,
    val movementVarianceSeconds: Float = 0.2f,

    // Fake Cues Settings
    val fakeCuesEnabled: Boolean = false,
    val fakeDurationMs: Long = 300L,
    val fakeVarianceEnabled: Boolean = false,
    val fakeVarianceMs: Long = 100L,

    /**
     * Optional corner to favour (about 40% of true cues, see [DrillRules.nextDirection]). Null = every
     * selected corner equally, as before. Not stored in presets; cleared when a preset or the corner
     * selection changes.
     */
    val focusDirection: CourtDirection? = null,

    /**
     * Favour the corners the player moves to slowly (see [SmartWeights]). Random drills without a
     * [focusDirection] only. Not stored in presets, and loading one leaves it as it is.
     */
    val smart: Boolean = false,

    /**
     * Sequence to play instead of random corners. While set, [selectedDirections], [focusDirection] and
     * the fake cue settings are ignored (but kept, for when the pattern is cleared). Not stored in presets.
     */
    val pattern: DrillPattern? = null
) {
    /** The corners this drill really uses. */
    val activeDirections: Set<CourtDirection> get() = pattern?.corners ?: selectedDirections

    /** Fake cues exist in random drills only. */
    val fakesActive: Boolean get() = fakeCuesEnabled && pattern == null
}

/**
 * Default drill for the Home "Quick Start Drill" button: one set of 20 reps to all six corners at a
 * steady 2-second pace, with no fake cues or timing variance, so it needs no setup.
 */
val QUICK_START_DRILL = DrillConfig(
    goalMode = DrillGoalMode.REPS,
    targetReps = 20,
    totalSets = 1,
    intervalSeconds = 2.0f,
    selectedDirections = CourtDirection.ALL
)

/** What the running (or just finished) drill is doing. */
data class DrillSessionState(
    val isDrillActive: Boolean = false,
    val isResting: Boolean = false,
    /** Drill (or rest countdown) is frozen; cues, timers and speed tracking resume where they left off. */
    val isPaused: Boolean = false,
    /** Seconds until the first call after Start, a pause or a skipped rest; null once calls are coming. */
    val countdownSeconds: Int? = null,
    val currentDirection: CourtDirection? = null,
    /** The shot to play at [currentDirection], when shots are called. A fake shows one too. */
    val currentShot: ShotType? = null,
    val isFakeActive: Boolean = false,
    /** This drill's calls and announcements are spoken (not beeps or silent). */
    val spokenCalls: Boolean = false,
    val currentSet: Int = 1,
    val currentSetReps: Int = 0,
    val totalCompletedReps: Int = 0,
    val timeRemainingSeconds: Int = 120,
    val restTimeRemaining: Int = 15,
    val showCompletionDialog: Boolean = false,
    /** True while the optional accelerometer is feeding this session. */
    val movementSensorActive: Boolean = false,
    /** Movement bursts detected by the accelerometer during active (non-rest) drilling. */
    val movementPulses: Int = 0,
    /** Live estimated movement speed (m/s), refreshed a few times per second. */
    val currentSpeedMs: Float = 0f,
    /** Speed results for the finished workout (overall and per direction); null until completion. */
    val speedSummary: MovementSpeedSummary? = null,
    /** Reaction results of the finished workout; null until completion, without a sensor, or when excluded. */
    val reactionSummary: ReactionSummary? = null,
    /** Why the finished workout has no reaction times, when there is a reason to tell. */
    val reactionExclusion: ReactionExclusion? = null,
    /** Active drilling time of the finished workout (rest and pauses excluded). */
    val activeSeconds: Long = 0L,
    /** Detected movements per active minute; null without a sensor or for very short sessions. */
    val movesPerMinute: Float? = null
) {
    /** The player is being called: not resting, paused or counting down. Only then does movement count. */
    val isCalling: Boolean get() = isDrillActive && !isResting && !isPaused && countdownSeconds == null
}

/** The setup and the running drill together, as the Footwork screens draw them. */
data class FootworkUiState(
    val config: DrillConfig = DrillConfig(),
    val session: DrillSessionState = DrillSessionState()
)

// ============================================================================
// VIEW MODEL
// ============================================================================

/**
 * Thin adapter between the Footwork screens and the app-wide [DrillSessionController], which owns the
 * running drill. Clearing this ViewModel doesn't stop a drill.
 */
class FootworkViewModel(
    private val controller: DrillSessionController = DrillSession.controller
) : ViewModel() {
    val uiState: FootworkUiState get() = controller.uiState

    fun toggleDrill() = controller.toggleDrill()
    fun startQuickDrill() = controller.startQuickDrill()
    fun startFocusDrill(focus: CourtDirection, intervalSeconds: Float) =
        controller.startFocusDrill(focus, intervalSeconds)
    fun clearFocusDirection() = controller.updateConfig { it.copy(focusDirection = null) }
    /** Smart mode replaces a focus corner. */
    fun setSmart(enabled: Boolean) = controller.updateConfig {
        it.copy(smart = enabled, focusDirection = if (enabled) null else it.focusDirection)
    }
    fun togglePause() = controller.togglePause()
    fun endDrill() = controller.endDrill()
    fun onBackDuringDrill() = controller.onBackDuringDrill()
    fun skipRest() = controller.skipRest()

    /** "Spoken calls couldn't be prepared"; null when there is nothing to say. */
    val cueNotice: StateFlow<String?> get() = controller.cues.notice
    fun dismissCueNotice() = controller.cues.dismissNotice()

    /** Gets the drill sounds ready and picks up a changed text-to-speech voice. */
    fun preloadCues() = controller.preloadCues()

    // --- Setters (UI Callbacks) ---

    fun saveCurrentPreset(name: String) {
        val repository = DatabaseProvider.repository ?: return
        val config = uiState.config
        val safeName = name.trim().ifEmpty { "Custom Drill" }
        viewModelScope.launch {
            runCatching { repository.saveDrillPreset(safeName, config) }
                .onFailure { logWarning("Footwork", "Unable to save drill preset: ${it.message}") }
        }
    }

    fun deleteSavedPreset(id: Long) {
        val repository = DatabaseProvider.repository ?: return
        viewModelScope.launch {
            runCatching { repository.deleteDrillPreset(id) }
                .onFailure { logWarning("Footwork", "Unable to delete drill preset: ${it.message}") }
        }
    }

    fun loadPreset(preset: SavedDrillPreset) {
        if (uiState.session.isDrillActive) return
        controller.updateConfig { preset.toDrillConfig(it) }
    }

    /** Plays [pattern] instead of random corners, or goes back to random with null. Other settings stay. */
    fun selectPattern(pattern: DrillPattern?) {
        if (uiState.session.isDrillActive) return
        controller.updateConfig { it.copy(pattern = pattern, focusDirection = null) }
    }

    /** Keeps the selected drill in step after its pattern was edited. */
    fun onPatternSaved(pattern: DrillPattern) {
        if (uiState.config.pattern?.id == pattern.id) selectPattern(pattern)
    }

    fun deletePattern(id: String) {
        val repository = DatabaseProvider.repository ?: return
        if (uiState.config.pattern?.id == id) selectPattern(null)
        viewModelScope.launch {
            runCatching { repository.patterns.delete(id) }
                .onFailure { logWarning("Footwork", "Unable to delete drill pattern: ${it.message}") }
        }
    }

    /** Loads an imported preset's settings. */
    fun loadShared(config: DrillConfig) {
        if (!uiState.session.isDrillActive) controller.updateConfig { config }
    }

    fun dismissCompletionDialog() = controller.dismissCompletionDialog()

    fun setInterval(seconds: Float) { controller.updateConfig { it.copy(intervalSeconds = seconds) } }
    fun setGoalMode(mode: DrillGoalMode) { controller.updateConfig { it.copy(goalMode = mode) } }
    fun setTargetReps(reps: Int) { controller.updateConfig { it.copy(targetReps = reps) } }
    fun setTargetDuration(seconds: Int) { controller.updateConfig { it.copy(targetDurationSeconds = seconds) } }
    fun setTotalSets(sets: Int) { controller.updateConfig { it.copy(totalSets = sets) } }
    fun setFakeCuesEnabled(enabled: Boolean) { controller.updateConfig { it.copy(fakeCuesEnabled = enabled) } }
    fun setFakeDuration(ms: Long) { controller.updateConfig { it.copy(fakeDurationMs = ms) } }

    fun setMovementVarianceEnabled(enabled: Boolean) { controller.updateConfig { it.copy(movementVarianceEnabled = enabled) } }
    fun setMovementVarianceSeconds(seconds: Float) {
        controller.updateConfig {
            it.copy(
                movementVarianceSeconds = DrillTiming.clampMovementVarianceSeconds(seconds)
            )
        }
    }
    fun setFakeVarianceEnabled(enabled: Boolean) { controller.updateConfig { it.copy(fakeVarianceEnabled = enabled) } }
    fun setFakeVarianceMs(ms: Long) {
        controller.updateConfig {
            it.copy(
                fakeVarianceMs = DrillTiming.clampFakeVarianceMillis(ms)
            )
        }
    }

    fun toggleDirection(direction: CourtDirection) {
        val current = uiState.config.selectedDirections
        val updated = if (current.contains(direction)) current - direction else current + direction
        controller.updateConfig { it.copy(selectedDirections = updated, focusDirection = null) }
    }

    fun setPresetDirections(directions: Set<CourtDirection>) {
        controller.updateConfig { it.copy(selectedDirections = directions, focusDirection = null) }
    }
}

/** The setup saved in this preset, on top of [base]. Unknown names from older data fall back to defaults. */
internal fun SavedDrillPreset.toDrillConfig(base: DrillConfig = DrillConfig()): DrillConfig {
    val mode = runCatching { DrillGoalMode.valueOf(goalMode) }.getOrDefault(DrillGoalMode.REPS)
    val directions = CourtDirection.decode(directionsCsv).toSet().ifEmpty { CourtDirection.ALL }
    return base.copy(
        goalMode = mode,
        targetReps = targetReps.toInt().coerceAtLeast(1),
        targetDurationSeconds = targetDurationSeconds.toInt().coerceAtLeast(1),
        totalSets = totalSets.toInt().coerceAtLeast(1),
        intervalSeconds = intervalSeconds.toFloat().coerceAtLeast(0.35f),
        selectedDirections = directions,
        fakeCuesEnabled = fakeCuesEnabled != 0L,
        fakeDurationMs = fakeDurationMs.coerceAtLeast(0L),
        fakeVarianceEnabled = fakeVarianceEnabled != 0L,
        fakeVarianceMs = DrillTiming.clampFakeVarianceMillis(fakeVarianceMs),
        movementVarianceEnabled = movementVarianceEnabled != 0L,
        movementVarianceSeconds = DrillTiming.clampMovementVarianceSeconds(
            movementVarianceSeconds.toFloat()
        ),
        focusDirection = null,
        pattern = null
    )
}
