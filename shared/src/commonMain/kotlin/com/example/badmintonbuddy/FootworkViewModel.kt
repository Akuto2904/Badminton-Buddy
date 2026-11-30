package com.example.badmintonbuddy

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.badmintonbuddy.db.SavedDrillPreset
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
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

class FootworkViewModel : ViewModel() {
    var uiState by mutableStateOf(FootworkUiState())
        private set

    private var drillJob: Job? = null
    private var timerJob: Job? = null
    private var restJob: Job? = null
    private val restDurationSeconds = 15
    private val speedTracker = MovementSpeedTracker()
    private var lastSpeedPublishMillis = 0L

    // Active drilling time: accumulated per segment so rest periods and pauses aren't counted.
    private var activeMillis = 0L
    private var activeSegmentStart: Long? = null

    private fun startActiveSegment() {
        if (activeSegmentStart == null) activeSegmentStart = currentTimeMillis()
    }

    private fun endActiveSegment() {
        activeSegmentStart?.let { activeMillis += (currentTimeMillis() - it).coerceAtLeast(0L) }
        activeSegmentStart = null
    }

    private fun playCueIfEnabled() {
        if (SettingsRepository.audioEnabled.value) {
            PlatformAudioPlayer.playSound("beep.mp3")
        }
    }

    // --- Actions: Toggling the Drill ---

    fun toggleDrill() {
        val session = uiState.session
        if (session.isDrillActive) {
            stopDrill()
        } else {
            startDrill()
        }
    }

    /** One-tap Home shortcut: loads the beginner-friendly [QUICK_START_DRILL] and starts it immediately. */
    fun startQuickDrill() {
        if (uiState.session.isDrillActive) return
        uiState = uiState.copy(config = QUICK_START_DRILL)
        startDrill()
    }

    /**
     * "Train this corner" from Progress: all six corners with [focus] favoured, at the player's usual
     * [intervalSeconds]; everything else is the Quick Start drill.
     */
    fun startFocusDrill(focus: CourtDirection, intervalSeconds: Float) {
        if (uiState.session.isDrillActive) return
        uiState = uiState.copy(
            config = QUICK_START_DRILL.copy(
                intervalSeconds = intervalSeconds.coerceIn(MIN_INTERVAL_SECONDS, MAX_INTERVAL_SECONDS),
                selectedDirections = CourtDirection.ALL,
                focusDirection = focus
            )
        )
        startDrill()
    }

    fun clearFocusDirection() {
        uiState = uiState.copy(config = uiState.config.copy(focusDirection = null))
    }

    private fun startDrill() {
        val config = uiState.config
        uiState = uiState.copy(
            session = uiState.session.copy(
                isDrillActive = true,
                isResting = false,
                isPaused = false,
                currentSet = 1,
                currentSetReps = 0,
                totalCompletedReps = 0,
                timeRemainingSeconds = config.targetDurationSeconds,
                currentDirection = null,
                isFakeActive = false,
                movementSensorActive = false,
                movementPulses = 0,
                currentSpeedMs = 0f,
                speedSummary = null
            )
        )
        speedTracker.reset()
        activeMillis = 0L
        activeSegmentStart = null
        startActiveSegment()
        startMovementSensor()
        launchDrillLoop()
        if (config.goalMode == DrillGoalMode.TIME) {
            launchTimerLoop()
        }
    }

    /** Optional and non-blocking: if no accelerometer exists the drill simply runs without it. */
    private fun startMovementSensor() {
        val available = runCatching { MovementSensor.isAvailable }.getOrDefault(false)
        if (!available) return
        runCatching {
            MovementSensor.start(
                onPulse = {
                    val session = uiState.session
                    if (session.isDrillActive && !session.isResting && !session.isPaused) {
                        uiState = uiState.copy(session = session.copy(movementPulses = session.movementPulses + 1))
                    }
                },
                onSpeed = ::onSpeedSample
            )
        }.onSuccess {
            uiState = uiState.copy(session = uiState.session.copy(movementSensorActive = true))
        }
    }

    /** Called ~50×/s; every sample feeds the tracker, but UI state is only refreshed every 150 ms. */
    private fun onSpeedSample(speedMs: Float) {
        val session = uiState.session
        if (!session.isDrillActive) return
        val idle = session.isResting || session.isPaused
        val shown = if (idle) 0f else speedMs
        if (!idle) speedTracker.onSpeed(speedMs)
        val now = currentTimeMillis()
        if (now - lastSpeedPublishMillis >= SPEED_PUBLISH_INTERVAL_MS) {
            lastSpeedPublishMillis = now
            val rounded = (shown * 10f + 0.5f).toInt() / 10f
            if (rounded != session.currentSpeedMs) {
                uiState = uiState.copy(session = session.copy(currentSpeedMs = rounded))
            }
        }
    }

    private fun stopMovementSensor() {
        runCatching { MovementSensor.stop() }
    }

    companion object {
        private const val SPEED_PUBLISH_INTERVAL_MS = 150L
        /** Pace bounds for the focus drill, matching the setup screen's pace control. */
        const val MIN_INTERVAL_SECONDS = 0.6f
        const val MAX_INTERVAL_SECONDS = 10f
    }

    override fun onCleared() {
        stopMovementSensor()
        super.onCleared()
    }

    /** Pauses a running drill or resumes a paused one (including a paused rest countdown). */
    fun togglePause() {
        val session = uiState.session
        if (!session.isDrillActive) return
        if (session.isPaused) resumeDrill() else pauseDrill()
    }

    /** Ends the active drill early without the completion summary. */
    fun endDrill() {
        if (uiState.session.isDrillActive) stopDrill()
    }

    /** System Back during a drill: first press pauses, a second press (while paused) ends the drill. */
    fun onBackDuringDrill() {
        if (uiState.session.isPaused) endDrill() else pauseDrill()
    }

    private fun pauseDrill() {
        endActiveSegment()
        drillJob?.cancel()
        timerJob?.cancel()
        restJob?.cancel()
        speedTracker.closeWindow()
        uiState = uiState.copy(
            session = uiState.session.copy(
                isPaused = true,
                currentDirection = null,
                isFakeActive = false,
                currentSpeedMs = 0f
            )
        )
    }

    private fun resumeDrill() {
        uiState = uiState.copy(session = uiState.session.copy(isPaused = false))
        if (uiState.session.isResting) {
            launchRestLoop()
        } else {
            startActiveSegment()
            launchDrillLoop()
            if (uiState.config.goalMode == DrillGoalMode.TIME) launchTimerLoop()
        }
    }

    private fun stopDrill() {
        endActiveSegment()
        stopMovementSensor()
        speedTracker.closeWindow()
        drillJob?.cancel()
        timerJob?.cancel()
        restJob?.cancel()
        uiState = uiState.copy(
            session = uiState.session.copy(
                isDrillActive = false,
                isResting = false,
                isPaused = false,
                currentDirection = null,
                isFakeActive = false
            )
        )
    }

    // --- The Core Drill Engine (Where the Variance Math lives) ---

    private fun launchDrillLoop() {
        drillJob?.cancel()
        drillJob = viewModelScope.launch {
            // Get-ready pause before the first move of a set, and after resuming from a pause
            delay(800L)

            while (uiState.session.isDrillActive && !uiState.session.isResting && !uiState.session.isPaused) {
                val config = uiState.config
                val session = uiState.session
                val pool = config.selectedDirections.toList()

                if (pool.isEmpty()) break

                // Pick target, avoiding immediate duplicates if possible (and favouring a focus corner if set)
                val trueTarget = DrillRules.nextDirection(
                    pool = pool,
                    previous = session.currentDirection,
                    focus = config.focusDirection,
                    random = kotlin.random.Random.Default
                ) ?: break

                val shouldFake = config.fakeCuesEnabled && pool.size > 1 && kotlin.random.Random.nextFloat() < 0.35f

                // 1. Calculate Fake Variance
                val actualFakeDuration = DrillTiming.fakeCueDurationMillis(
                    baseDurationMillis = config.fakeDurationMs,
                    varianceEnabled = config.fakeVarianceEnabled,
                    maxVarianceMillis = config.fakeVarianceMs,
                    randomAdditionMillis = if (config.fakeVarianceEnabled) {
                        kotlin.random.Random.nextLong(
                            DrillTiming.clampFakeVarianceMillis(config.fakeVarianceMs) + 1L
                        )
                    } else {
                        0L
                    }
                )

                if (shouldFake) {
                    var fakeTarget = pool.random()
                    while (fakeTarget == trueTarget) { fakeTarget = pool.random() }

                    uiState = uiState.copy(session = uiState.session.copy(currentDirection = fakeTarget, isFakeActive = true))
                    speedTracker.onCue(null) // movement toward a fake isn't credited to any direction
                    playCueIfEnabled()
                    delay(actualFakeDuration)
                }

                if (!uiState.session.isDrillActive || uiState.session.isResting) break

                // Display True Target
                uiState = uiState.copy(
                    session = uiState.session.copy(
                        currentDirection = trueTarget,
                        isFakeActive = false,
                        currentSetReps = session.currentSetReps + 1,
                        totalCompletedReps = session.totalCompletedReps + 1
                    )
                )
                speedTracker.onCue(trueTarget)
                playCueIfEnabled()

                val repGoalReached = DrillRules.repLimitReached(config, uiState.session)

                // 2. Calculate Movement Variance
                val maxMovementVariance = DrillTiming.clampMovementVarianceSeconds(
                    config.movementVarianceSeconds
                )
                val maxVarianceMillis = (maxMovementVariance * 1_000f).toLong()
                val actualMovementInterval = DrillTiming.movementIntervalMillis(
                    baseIntervalSeconds = config.intervalSeconds,
                    varianceEnabled = config.movementVarianceEnabled,
                    maxVarianceSeconds = maxMovementVariance,
                    randomAdditionMillis = if (config.movementVarianceEnabled) {
                        kotlin.random.Random.nextLong(maxVarianceMillis + 1L)
                    } else {
                        0L
                    }
                )

                // 3. Ensure delay doesn't drop below 350ms (so it remains humanly playable)
                val finalDelayMs = if (shouldFake) {
                    (actualMovementInterval - actualFakeDuration).coerceAtLeast(350L)
                } else {
                    actualMovementInterval
                }
                delay(finalDelayMs)

                // Rep goal: complete after the final move's interval so that move is measured too.
                if (repGoalReached) {
                    handleSetCompleted()
                    break
                }
            }
        }
    }

    private fun launchTimerLoop() {
        timerJob?.cancel()
        timerJob = viewModelScope.launch {
            while (uiState.session.isDrillActive && !uiState.session.isResting && !uiState.session.isPaused &&
                uiState.session.timeRemainingSeconds > 0
            ) {
                delay(1000L)
                uiState = uiState.copy(session = uiState.session.copy(timeRemainingSeconds = uiState.session.timeRemainingSeconds - 1))
                if (uiState.session.timeRemainingSeconds <= 0) {
                    handleSetCompleted()
                    break
                }
            }
        }
    }

    private fun handleSetCompleted() {
        val config = uiState.config
        val session = uiState.session
        drillJob?.cancel()
        timerJob?.cancel()
        speedTracker.closeWindow()
        endActiveSegment()

        if (DrillRules.hasMoreSets(config, session)) {
            // Start Rest
            uiState = uiState.copy(
                session = DrillRules.beginRest(session, restDurationSeconds)
            )
            playCueIfEnabled()
            launchRestLoop()
        } else {
            val activeSeconds = activeMillis / 1000L
            val speedSummary = if (session.movementSensorActive) speedTracker.summary() else null
            val movesPerMinute = SessionMetrics.movesPerMinute(
                session.movementPulses, activeSeconds, session.movementSensorActive
            )
            val extras = SessionExtras(
                activeSeconds = activeSeconds,
                targetReps = config.targetReps,
                targetDurationSeconds = config.targetDurationSeconds,
                directions = config.selectedDirections,
                fakeCuesEnabled = config.fakeCuesEnabled,
                sensorActive = session.movementSensorActive,
                movementPulses = session.movementPulses,
                speed = speedSummary
            )
            val repository = DatabaseProvider.repository
            if (repository != null) {
                viewModelScope.launch {
                    try {
                        repository.logCompletedDrill(
                            goalMode = config.goalMode.displayName,
                            totalSets = config.totalSets,
                            totalReps = session.totalCompletedReps,
                            paceSeconds = config.intervalSeconds,
                            zonesCount = config.selectedDirections.size,
                            extras = extras
                        )
                    } catch (exception: Exception) {
                        println("Unable to save completed drill history: ${exception.message}")
                    }
                }
            }

            // Entire workout complete
            stopMovementSensor()
            uiState = uiState.copy(
                session = uiState.session.copy(
                    isDrillActive = false,
                    isResting = false,
                    currentDirection = null,
                    isFakeActive = false,
                    showCompletionDialog = true,
                    currentSpeedMs = 0f,
                    speedSummary = speedSummary,
                    activeSeconds = activeSeconds,
                    movesPerMinute = movesPerMinute
                )
            )
            playCueIfEnabled()
        }
    }

    private fun launchRestLoop() {
        restJob?.cancel()
        restJob = viewModelScope.launch {
            while (uiState.session.isDrillActive && uiState.session.isResting && uiState.session.restTimeRemaining > 0) {
                delay(1000L)
                uiState = uiState.copy(session = uiState.session.copy(restTimeRemaining = uiState.session.restTimeRemaining - 1))
            }
            if (uiState.session.isDrillActive && uiState.session.isResting && uiState.session.restTimeRemaining <= 0) {
                skipRest() // Auto advance when timer hits 0
            }
        }
    }

    fun skipRest() {
        val config = uiState.config
        restJob?.cancel()
        uiState = uiState.copy(
            session = DrillRules.beginNextSet(uiState.session, config).copy(isPaused = false)
        )
        startActiveSegment()
        playCueIfEnabled()
        launchDrillLoop()
        if (config.goalMode == DrillGoalMode.TIME) launchTimerLoop()
    }

    // --- Setters (UI Callbacks) ---

    fun saveCurrentPreset(name: String) {
        val repository = DatabaseProvider.repository ?: return
        val config = uiState.config
        val safeName = name.trim().ifEmpty { "Custom Drill" }
        viewModelScope.launch {
            runCatching { repository.saveDrillPreset(safeName, config) }
                .onFailure { println("Unable to save drill preset: ${it.message}") }
        }
    }

    fun deleteSavedPreset(id: Long) {
        val repository = DatabaseProvider.repository ?: return
        viewModelScope.launch {
            runCatching { repository.deleteDrillPreset(id) }
                .onFailure { println("Unable to delete drill preset: ${it.message}") }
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

        uiState = uiState.copy(
            config = uiState.config.copy(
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
        )
    }

    fun dismissCompletionDialog() {
        uiState = uiState.copy(session = uiState.session.copy(showCompletionDialog = false))
    }

    fun setInterval(seconds: Float) { uiState = uiState.copy(config = uiState.config.copy(intervalSeconds = seconds)) }
    fun setGoalMode(mode: DrillGoalMode) { uiState = uiState.copy(config = uiState.config.copy(goalMode = mode)) }
    fun setTargetReps(reps: Int) { uiState = uiState.copy(config = uiState.config.copy(targetReps = reps)) }
    fun setTargetDuration(seconds: Int) { uiState = uiState.copy(config = uiState.config.copy(targetDurationSeconds = seconds)) }
    fun setTotalSets(sets: Int) { uiState = uiState.copy(config = uiState.config.copy(totalSets = sets)) }
    fun setFakeCuesEnabled(enabled: Boolean) { uiState = uiState.copy(config = uiState.config.copy(fakeCuesEnabled = enabled)) }
    fun setFakeDuration(ms: Long) { uiState = uiState.copy(config = uiState.config.copy(fakeDurationMs = ms)) }

    fun setMovementVarianceEnabled(enabled: Boolean) { uiState = uiState.copy(config = uiState.config.copy(movementVarianceEnabled = enabled)) }
    fun setMovementVarianceSeconds(seconds: Float) {
        uiState = uiState.copy(
            config = uiState.config.copy(
                movementVarianceSeconds = DrillTiming.clampMovementVarianceSeconds(seconds)
            )
        )
    }
    fun setFakeVarianceEnabled(enabled: Boolean) { uiState = uiState.copy(config = uiState.config.copy(fakeVarianceEnabled = enabled)) }
    fun setFakeVarianceMs(ms: Long) {
        uiState = uiState.copy(
            config = uiState.config.copy(
                fakeVarianceMs = DrillTiming.clampFakeVarianceMillis(ms)
            )
        )
    }

    fun toggleDirection(direction: CourtDirection) {
        val current = uiState.config.selectedDirections
        val updated = if (current.contains(direction)) current - direction else current + direction
        uiState = uiState.copy(config = uiState.config.copy(selectedDirections = updated, focusDirection = null))
    }

    fun setPresetDirections(directions: Set<CourtDirection>) {
        uiState = uiState.copy(config = uiState.config.copy(selectedDirections = directions, focusDirection = null))
    }
}