package com.example.badmintonbuddy

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.badmintonbuddy.db.SavedDrillPreset
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

// ============================================================================
// STATE DATA CLASSES
// ============================================================================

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
    val focusDirection: CourtDirection? = null
)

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

data class DrillSessionState(
    val isDrillActive: Boolean = false,
    val isResting: Boolean = false,
    /** Drill (or rest countdown) is frozen; cues, timers and speed tracking resume where they left off. */
    val isPaused: Boolean = false,
    val currentDirection: CourtDirection? = null,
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
    /** Active drilling time of the finished workout (rest and pauses excluded). */
    val activeSeconds: Long = 0L,
    /** Detected movements per active minute; null without a sensor or for very short sessions. */
    val movesPerMinute: Float? = null
)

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
        val goalMode = runCatching { DrillGoalMode.valueOf(preset.goalMode) }
            .getOrDefault(DrillGoalMode.REPS)
        val directions = preset.directionsCsv
            .split(",")
            .mapNotNull { token ->
                runCatching { CourtDirection.valueOf(token.trim()) }.getOrNull()
            }
            .toSet()
            .ifEmpty { CourtDirection.ALL }

        controller.updateConfig {
            it.copy(
                goalMode = goalMode,
                targetReps = preset.targetReps.toInt().coerceAtLeast(1),
                targetDurationSeconds = preset.targetDurationSeconds.toInt().coerceAtLeast(1),
                totalSets = preset.totalSets.toInt().coerceAtLeast(1),
                intervalSeconds = preset.intervalSeconds.toFloat().coerceAtLeast(0.35f),
                selectedDirections = directions,
                fakeCuesEnabled = preset.fakeCuesEnabled != 0L,
                fakeDurationMs = preset.fakeDurationMs.coerceAtLeast(0L),
                fakeVarianceEnabled = preset.fakeVarianceEnabled != 0L,
                fakeVarianceMs = DrillTiming.clampFakeVarianceMillis(preset.fakeVarianceMs),
                movementVarianceEnabled = preset.movementVarianceEnabled != 0L,
                movementVarianceSeconds = DrillTiming.clampMovementVarianceSeconds(
                    preset.movementVarianceSeconds.toFloat()
                ),
                focusDirection = null
            )
        }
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
