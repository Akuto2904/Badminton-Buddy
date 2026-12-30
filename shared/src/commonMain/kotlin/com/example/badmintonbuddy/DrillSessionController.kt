package com.example.badmintonbuddy

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlin.random.Random
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** The one drill session of the app. It lives as long as the process, not a screen. */
object DrillSession {
    val controller: DrillSessionController by lazy {
        DrillSessionController(
            scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
            cues = DrillCues(
                sounds = PlatformDrillSounds,
                settings = { SettingsRepository.drillCues.value },
                audioEnabled = { SettingsRepository.audioEnabled.value }
            ),
            sensor = PhoneMotionSensor,
            background = PlatformDrillBackground,
            settings = { SettingsRepository.drillCues.value },
            saveDrill = ::saveToHistory,
            recentSpeeds = { DatabaseProvider.repository?.recentCornerSpeeds(SmartWeights.SESSIONS).orEmpty() }
        )
    }

    private suspend fun saveToHistory(drill: FinishedDrill) {
        DatabaseProvider.repository?.logCompletedDrill(
            goalMode = drill.config.goalMode.displayName,
            totalSets = drill.setsPlayed,
            totalReps = drill.totalReps,
            paceSeconds = drill.config.intervalSeconds,
            zonesCount = drill.config.activeDirections.size,
            extras = drill.extras,
            completedAtMillis = drill.finishedAtMillis
        )
    }
}

/**
 * The drill engine: picks corners, times cues, rests and sets, and tracks movement. It belongs to the
 * app rather than a screen, so a drill keeps running with the screen off or the app in the background
 * (see [DrillBackground]). Use it from the main thread only.
 */
class DrillSessionController internal constructor(
    private val scope: CoroutineScope,
    val cues: DrillCues,
    private val sensor: DrillMotionSensor,
    private val background: DrillBackground,
    private val settings: () -> DrillCueSettings,
    private val saveDrill: suspend (FinishedDrill) -> Unit,
    /** Per-corner speeds of the latest drills that have any, for Smart mode. */
    private val recentSpeeds: suspend () -> List<Map<CourtDirection, CornerSpeed>> = { emptyList() },
    private val now: () -> Long = ::currentTimeMillis,
    private val random: Random = Random.Default
) {
    private var composeState by mutableStateOf(FootworkUiState())
    private val _state = MutableStateFlow(FootworkUiState())

    /** The session for observers outside Compose, such as the notification. */
    val state: StateFlow<FootworkUiState> = _state.asStateFlow()

    /** The session for screens (reading it in a composable recomposes on change). */
    var uiState: FootworkUiState
        get() = composeState
        private set(value) {
            composeState = value
            _state.value = value
        }

    private var setStartJob: Job? = null
    private var drillJob: Job? = null
    private var timerJob: Job? = null
    private var restJob: Job? = null
    private val speedTracker = MovementSpeedTracker()
    private var lastSpeedPublishMillis = 0L
    private val reactionTracker = ReactionTracker()
    /** Set as soon as anything makes this session's reaction times meaningless. */
    private var reactionExclusion: ReactionExclusion? = null
    /** What Smart mode knows from earlier drills; null until loaded. */
    private var smartHistory: List<Map<CourtDirection, CornerSpeed>>? = null

    /** The training plan session that is running, if any. */
    private var blocks: BlockRun? = null

    /** Goes up with every drill, so the tail of a finished one can't release the next one's service. */
    private var generation = 0
    /** When the drill was last started or resumed; see [MAX_RUN_MILLIS]. */
    private var runStartedAt = 0L
    private var pausedAt = 0L

    // Active drilling time: accumulated per segment so rest periods and pauses aren't counted.
    private var activeMillis = 0L
    private var activeSegmentStart: Long? = null

    private val tickLeadMillis: Long
        get() = settings().let { if (it.splitStepEnabled) it.splitStepLeadMillis else 0L }

    private fun startActiveSegment() {
        if (activeSegmentStart == null) activeSegmentStart = now()
    }

    private fun endActiveSegment() {
        activeSegmentStart?.let { activeMillis += (now() - it).coerceAtLeast(0L) }
        activeSegmentStart = null
    }

    /** Runs part of the engine; an unexpected error ends the drill, so nothing stays held. */
    private fun engine(block: suspend CoroutineScope.() -> Unit): Job = scope.launch {
        try {
            block()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            logWarning("DrillSession", "Drill stopped after an error: $error")
            stopDrill(announce = false)
        }
    }

    // --- Setup ---

    fun updateConfig(change: (DrillConfig) -> DrillConfig) {
        uiState = uiState.copy(config = change(uiState.config))
    }

    fun closeSummary() {
        uiState = uiState.copy(session = uiState.session.copy(finished = null))
    }

    fun preloadCues() {
        if (uiState.session.isDrillActive) return
        scope.launch {
            try {
                cues.preload()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                logWarning("DrillSession", "Unable to prepare drill sounds: $error")
            }
        }
    }

    // --- Training plans ---

    /** The drills of one plan session, played one after the other as a single run. */
    private class BlockRun(
        val drills: List<DrillConfig>,
        val restSeconds: Int,
        val onEnd: (List<FinishedDrill>, Boolean) -> Unit,
        /** The setup on the Footwork screen, put back afterwards. */
        val configBefore: DrillConfig
    ) {
        val finished = mutableListOf<FinishedDrill>()
        val next: DrillConfig? get() = drills.getOrNull(finished.size)
        val position: BlockPosition get() = BlockPosition((finished.size + 1).coerceAtMost(drills.size), drills.size)
    }

    /**
     * Plays [drills] in a row with [restSeconds] between them, also with the phone in a pocket. Each is saved to
     * the history as it finishes. [onEnd] is called once, however the session ends, with the drills that have a
     * result and whether every one was played to its goal. False if a drill is already running.
     */
    fun startBlocks(drills: List<DrillConfig>, restSeconds: Int, onEnd: (List<FinishedDrill>, completed: Boolean) -> Unit): Boolean {
        if (uiState.session.isDrillActive || drills.isEmpty()) return false
        blocks = BlockRun(drills, restSeconds, onEnd, uiState.config)
        updateConfig { drills.first() }
        startDrill()
        return true
    }

    /** Ends the plan session, if one is running. Called after the drill's own state is final. */
    private fun endBlocks(completed: Boolean) {
        val run = blocks ?: return
        blocks = null
        updateConfig { run.configBefore }
        run.onEnd(run.finished.toList(), completed)
    }

    /** Rests before the next drill of the session. The sensor and the background service stay on. */
    private fun restBeforeBlock(run: BlockRun, next: DrillConfig, finished: FinishedDrill) {
        speedTracker.reset()
        reactionTracker.reset()
        smartHistory = null
        activeMillis = 0L
        uiState = FootworkUiState(next, DrillRules.beginBlockRest(uiState.session, run.restSeconds).copy(finished = finished, block = run.position))
        scope.launch {
            try {
                saveDrill(finished)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                logWarning("DrillSession", "Unable to save completed drill history: ${error.message}")
            }
        }
        cues.announce(CuePhrases.rest(run.restSeconds), beep = true)
        launchRestLoop()
    }

    /** Ends any drill and forgets its setup ("Reset all app data"). */
    fun reset() {
        if (uiState.session.isDrillActive) stopDrill(announce = false)
        uiState = FootworkUiState()
    }

    // --- Starting, pausing and ending ---

    fun toggleDrill() {
        if (uiState.session.isDrillActive) endDrill() else startDrill()
    }

    /** The drill that just ended once more, from its summary. */
    fun goAgain() {
        val last = uiState.session.finished ?: return
        updateConfig { last.config }
        startDrill()
    }

    /** One-tap start from Today: loads the beginner-friendly [QUICK_START_DRILL] and starts it immediately. */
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

    private fun startDrill() {
        val config = uiState.config
        generation++
        runStartedAt = now()
        uiState = uiState.copy(
            session = uiState.session.copy(
                isDrillActive = true,
                isResting = false,
                isPaused = false,
                countdownSeconds = null,
                currentSet = 1,
                currentSetReps = 0,
                totalCompletedReps = 0,
                block = blocks?.position,
                timeRemainingSeconds = config.targetDurationSeconds,
                currentDirection = null,
                currentShot = null,
                isFakeActive = false,
                spokenCalls = false,
                movementSensorActive = false,
                movementPulses = 0,
                currentSpeedMs = 0f,
                finished = null
            )
        )
        speedTracker.reset()
        reactionTracker.reset()
        reactionExclusion = null
        smartHistory = null
        activeMillis = 0L
        activeSegmentStart = null
        // Started while the app is on screen, which is what lets it play sound in the background later.
        background.running()
        startMovementSensor()
        launchSet(CuePhrases.GET_READY, beep = false, countdown = settings().countdownSeconds)
    }

    /**
     * Optional and non-blocking: if no accelerometer exists the drill simply runs without it. In group
     * mode the phone isn't on a player, so it stays off.
     */
    private fun startMovementSensor() {
        if (settings().groupMode) return
        val available = runCatching { sensor.isAvailable }.getOrDefault(false)
        if (!available) return
        runCatching {
            sensor.start(
                onPulse = {
                    val session = uiState.session
                    if (session.isCalling) {
                        uiState = uiState.copy(session = session.copy(movementPulses = session.movementPulses + 1))
                    }
                },
                onSpeed = ::onSpeedSample,
                // Also fed during rests, so the tracker knows whether the player has settled.
                onMotion = { magnitude, at -> if (uiState.session.isDrillActive) reactionTracker.onSample(magnitude, at) }
            )
        }.onSuccess {
            uiState = uiState.copy(session = uiState.session.copy(movementSensorActive = true))
        }
    }

    /** Called ~50×/s; every sample feeds the tracker, but UI state is only refreshed every 150 ms. */
    private fun onSpeedSample(speedMs: Float) {
        val session = uiState.session
        if (!session.isDrillActive) return
        val idle = !session.isCalling
        val shown = if (idle) 0f else speedMs
        if (!idle) speedTracker.onSpeed(speedMs, sensor.clockMillis())
        val time = now()
        if (time - lastSpeedPublishMillis >= SPEED_PUBLISH_INTERVAL_MS) {
            lastSpeedPublishMillis = time
            val rounded = (shown * 10f + 0.5f).toInt() / 10f
            if (rounded != session.currentSpeedMs) {
                uiState = uiState.copy(session = session.copy(currentSpeedMs = rounded))
            }
        }
    }

    private fun stopMovementSensor() {
        runCatching { sensor.stop() }
    }

    /** Pauses a running drill or resumes a paused one (including a paused rest countdown). */
    fun togglePause() {
        val session = uiState.session
        if (!session.isDrillActive) return
        if (session.isPaused) resumeDrill() else pauseDrill()
    }

    /**
     * Ends the drill before its goal. The reps so far are summed up and saved like those of a finished
     * drill; without any there is nothing to save.
     */
    fun endDrill() {
        val session = uiState.session
        if (!session.isDrillActive) return
        if (session.totalCompletedReps == 0) {
            stopDrill()
        } else {
            cues.stop()
            finishDrill(early = true, cutShort = true)
        }
    }

    /** System Back: pauses a running drill, ends a paused one, and closes the summary of one that is over. */
    fun onBack() {
        val session = uiState.session
        when {
            !session.isDrillActive -> closeSummary()
            session.isPaused -> endDrill()
            else -> pauseDrill()
        }
    }

    private fun cancelJobs() {
        setStartJob?.cancel()
        drillJob?.cancel()
        timerJob?.cancel()
        restJob?.cancel()
    }

    private fun pauseDrill() {
        if (!uiState.session.isDrillActive || uiState.session.isPaused) return
        pausedAt = now()
        endActiveSegment()
        cancelJobs()
        closeWindows(cutShort = true)
        uiState = uiState.copy(
            session = uiState.session.copy(
                isPaused = true,
                countdownSeconds = null,
                currentDirection = null,
                currentShot = null,
                isFakeActive = false,
                currentSpeedMs = 0f
            )
        )
        cues.stop()
        cues.announce(CuePhrases.PAUSED, beep = false)
        background.paused()
    }

    private fun resumeDrill() {
        runStartedAt = now()
        uiState = uiState.copy(session = uiState.session.copy(isPaused = false))
        background.running()
        if (uiState.session.isResting) {
            cues.announce(CuePhrases.RESUMING, beep = false)
            launchRestLoop()
        } else {
            launchSet(CuePhrases.RESUMING, beep = false, countdown = settings().resumeCountdownSeconds)
        }
    }

    /** Ends the last call's measurements. When it was [cutShort], not moving for it isn't held against the player. */
    private fun closeWindows(cutShort: Boolean) {
        speedTracker.closeWindow(cutShort)
        reactionTracker.close(sensor.clockMillis())
    }

    /** Ends the drill without a result: nothing was done yet, its setup is being reset, or something broke. */
    private fun stopDrill(announce: Boolean = true) {
        endActiveSegment()
        stopMovementSensor()
        cancelJobs()
        uiState = uiState.copy(
            session = uiState.session.copy(
                isDrillActive = false,
                isResting = false,
                isPaused = false,
                countdownSeconds = null,
                currentDirection = null,
                currentShot = null,
                isFakeActive = false
            )
        )
        cues.stop()
        releaseBackground(if (announce) cues.announce(CuePhrases.ENDED, beep = false) else 0L)
        endBlocks(completed = false)
    }

    /** Lets go of the service and wake lock once [save] is done and the last sound has played. */
    private fun releaseBackground(soundMillis: Long, save: (suspend () -> Unit)? = null) {
        val finished = generation
        scope.launch {
            try {
                save?.invoke()
                if (soundMillis > 0L) delay(soundMillis + SOUND_TAIL_MILLIS)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                logWarning("DrillSession", "Unable to save completed drill history: ${error.message}")
            } finally {
                if (finished == generation) background.ended()
            }
        }
    }

    // --- The core drill engine ---

    /**
     * Gets the sounds ready, announces the set (or beeps), then starts its cues and timer: after counting
     * down [countdown] seconds, or with 0 after a short get-ready pause.
     */
    private fun launchSet(phrase: CuePhrase, beep: Boolean, countdown: Int) {
        setStartJob?.cancel()
        setStartJob = engine {
            val spoken = cues.begin()
            uiState = uiState.copy(session = uiState.session.copy(spokenCalls = spoken))
            checkReactionExclusion()
            if (uiState.config.smart && smartHistory == null) smartHistory = loadSmartHistory()
            if (countdown > 0) {
                countDown(countdown, cues.announce(phrase, beep))
                startActiveSegment()
                launchDrillLoop(getReadyMillis = 0L)
            } else {
                startActiveSegment()
                launchDrillLoop(DrillTiming.getReadyMillis(cues.announce(phrase, beep), tickLeadMillis))
            }
            if (uiState.config.goalMode == DrillGoalMode.TIME) launchTimerLoop()
        }
    }

    /** Counts down to the first call, on screen and aloud. The split-step tick comes in the last second. */
    private suspend fun countDown(seconds: Int, announcementMillis: Long) {
        for (left in seconds downTo 1) {
            uiState = uiState.copy(session = uiState.session.copy(countdownSeconds = left))
            // The announcement has the first second, and longer if it needs it: a number would cut it off.
            val elapsed = (seconds - left) * 1_000L
            if (elapsed > 0L && elapsed >= announcementMillis) cues.countDown(left)
            if (left > 1) delay(1_000L) else waitForCue(1_000L)
        }
        uiState = uiState.copy(session = uiState.session.copy(countdownSeconds = null))
    }

    /** Checked before every set and at the end, because a speaker can connect during a drill. */
    private fun checkReactionExclusion() {
        if (reactionExclusion != null) return
        reactionExclusion = when {
            settings().groupMode -> ReactionExclusion.GROUP_MODE
            cues.delayedByBluetooth() -> ReactionExclusion.BLUETOOTH
            else -> null
        }
    }

    /** Without history Smart mode plays evenly, so a failure never holds up a drill. */
    private suspend fun loadSmartHistory(): List<Map<CourtDirection, CornerSpeed>> = try {
        recentSpeeds()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: Exception) {
        logWarning("DrillSession", "Unable to load earlier speeds: ${error.message}")
        emptyList()
    }

    /** This drill counts too, so Smart mode adapts while the player drills. */
    private fun smartSpeeds(config: DrillConfig): Map<CourtDirection, CornerSpeed> {
        // Without a single move the phone probably isn't on the player, as for saved drills.
        val current = speedTracker.summary().takeIf { it.hasData }?.let { CornerSpeed.of(it.perDirection, it.still) }
        return SmartWeights.speeds(config.selectedDirections.toList(), current.orEmpty(), smartHistory.orEmpty())
    }

    /**
     * Plays and shows a cue. Returns when it started, on the sensor's clock: a spoken call starts when it
     * is played, and in Beep mode the arrow is the cue. The phone doesn't report when a sound really leaves
     * the speaker, so its small, steady delay is part of the reaction time.
     */
    private fun startCue(corner: CourtDirection, shot: ShotType?, show: (DrillSessionState) -> DrillSessionState): Long {
        val calledAt = sensor.clockMillis()
        cues.call(corner, shot)
        uiState = uiState.copy(session = show(uiState.session))
        return if (uiState.session.spokenCalls) calledAt else sensor.clockMillis()
    }

    /** Waits [gapMillis] until the next cue, with the split-step tick on the way if it is on. */
    private suspend fun waitForCue(gapMillis: Long) {
        val options = settings()
        val wait = DrillTiming.splitStepWait(gapMillis, options.splitStepEnabled, options.splitStepLeadMillis)
        delay(wait.beforeTickMillis)
        wait.tickLeadMillis?.let { lead ->
            cues.tick()
            delay(lead)
        }
    }

    /** Renews the background hold, or pauses a drill that has been left running for hours. */
    private fun keepAlive() {
        if (now() - runStartedAt >= MAX_RUN_MILLIS) pauseDrill() else background.running()
    }

    private fun launchDrillLoop(getReadyMillis: Long) {
        drillJob?.cancel()
        drillJob = engine {
            waitForCue(getReadyMillis)

            while (uiState.session.isDrillActive && !uiState.session.isResting && !uiState.session.isPaused) {
                val config = uiState.config
                val session = uiState.session
                val source = cueSourceFor(config, settings().callShots, random, if (config.smart) smartSpeeds(config) else emptyMap())
                val cue = source.next(CuePosition(session.currentDirection, session.currentSetReps)) ?: break
                val trueTarget = cue.corner

                // 1. Movement interval with variance
                val maxMovementVariance = DrillTiming.clampMovementVarianceSeconds(config.movementVarianceSeconds)
                val maxVarianceMillis = (maxMovementVariance * 1_000f).toLong()
                val interval = DrillTiming.movementIntervalMillis(
                    baseIntervalSeconds = config.intervalSeconds,
                    varianceEnabled = config.movementVarianceEnabled,
                    maxVarianceSeconds = maxMovementVariance,
                    randomAdditionMillis = if (config.movementVarianceEnabled) {
                        random.nextLong(maxVarianceMillis + 1L)
                    } else {
                        0L
                    }
                )

                // 2. Fake cue, with its own variance
                var fakeMillis: Long? = null
                val fakeTarget = if (cue.hasFake) source.fakeCorner(cue) else null
                if (fakeTarget != null) {
                    val configured = DrillTiming.fakeCueDurationMillis(
                        baseDurationMillis = config.fakeDurationMs,
                        varianceEnabled = config.fakeVarianceEnabled,
                        maxVarianceMillis = config.fakeVarianceMs,
                        randomAdditionMillis = if (config.fakeVarianceEnabled) {
                            random.nextLong(DrillTiming.clampFakeVarianceMillis(config.fakeVarianceMs) + 1L)
                        } else {
                            0L
                        }
                    )
                    val duration = DrillTiming.spokenFakeMillis(
                        configured, cues.callMillis(fakeTarget), cues.callMillis(trueTarget, cue.shot), interval
                    )
                    fakeMillis = duration

                    // With shots on, a fake without one would give itself away on screen. The voice says only
                    // the corner, because the real call comes before a shot could be heard.
                    val fakeShot = if (settings().callShots) ShotType.forCorner(fakeTarget).random(random) else null
                    val fakeAt = startCue(fakeTarget, null) {
                        it.copy(currentDirection = fakeTarget, currentShot = fakeShot, isFakeActive = true)
                    }
                    reactionTracker.onFake(fakeAt)
                    speedTracker.onCue(null) // movement toward a fake isn't credited to any direction
                    delay(duration)
                }

                if (!uiState.session.isDrillActive || uiState.session.isResting) break

                // 3. True target
                val cueAt = startCue(trueTarget, cue.shot) {
                    it.copy(
                        currentDirection = trueTarget,
                        currentShot = cue.shot,
                        isFakeActive = false,
                        currentSetReps = session.currentSetReps + 1,
                        totalCompletedReps = session.totalCompletedReps + 1
                    )
                }
                val gap = DrillTiming.delayAfterCueMillis(interval, fakeMillis)
                reactionTracker.onCue(trueTarget, cueAt, gap)
                speedTracker.onCue(
                    trueTarget,
                    if (reactionTracker.settled) cueAt else cueAt + MovementSpeedTracker.carryOverMillis(gap),
                    afterFake = fakeMillis != null
                )
                keepAlive()

                if (DrillRules.repLimitReached(config, uiState.session)) {
                    // Rep goal: complete after the final move's interval so that move is measured too.
                    // No cue follows, so there is no split-step tick.
                    delay(gap)
                    handleSetCompleted()
                    break
                }
                waitForCue(gap)
            }
        }
    }

    private fun launchTimerLoop() {
        timerJob?.cancel()
        timerJob = engine {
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
        // A timed set ends whenever its clock does, often just after a call.
        val cutShort = config.goalMode == DrillGoalMode.TIME
        if (!DrillRules.hasMoreSets(config, session)) {
            finishDrill(early = false, cutShort)
            return
        }
        cancelJobs()
        closeWindows(cutShort)
        endActiveSegment()
        uiState = uiState.copy(session = DrillRules.beginRest(session, config.restSeconds))
        cues.announce(CuePhrases.rest(config.restSeconds), beep = true)
        launchRestLoop()
    }

    /** The drill is over, at its goal or [early]: sums it up, saves it and lets the phone go. */
    private fun finishDrill(early: Boolean, cutShort: Boolean) {
        val config = uiState.config
        val session = uiState.session
        cancelJobs()
        closeWindows(cutShort)
        endActiveSegment()
        checkReactionExclusion()
        val sensorActive = session.movementSensorActive
        val drill = FinishedDrill(
            config = config,
            setsPlayed = DrillRules.setsPlayed(session),
            totalReps = session.totalCompletedReps,
            finishedAtMillis = if (session.isPaused) pausedAt else now(),
            endedEarly = early && config.goalMode != DrillGoalMode.CONTINUOUS,
            extras = SessionExtras(
                activeSeconds = activeMillis / 1000L,
                targetReps = config.targetReps,
                targetDurationSeconds = config.targetDurationSeconds,
                directions = config.activeDirections,
                fakeCuesEnabled = config.fakesActive,
                sensorActive = sensorActive,
                movementPulses = session.movementPulses,
                speed = if (sensorActive) speedTracker.summary() else null,
                reactions = if (sensorActive && reactionExclusion == null) reactionTracker.summary() else null
            ),
            reactionExclusion = reactionExclusion
        )
        val run = blocks
        run?.finished?.add(drill)
        val next = run?.next
        if (next != null && !early) {
            restBeforeBlock(run, next, drill)
            return
        }
        stopMovementSensor()
        uiState = uiState.copy(
            session = session.copy(
                isDrillActive = false,
                isResting = false,
                isPaused = false,
                countdownSeconds = null,
                currentDirection = null,
                currentShot = null,
                isFakeActive = false,
                currentSpeedMs = 0f,
                finished = drill
            )
        )
        val sound = if (early) cues.announce(CuePhrases.ENDED, beep = false)
        else maxOf(cues.announce(CuePhrases.COMPLETE, beep = true), BEEP_MILLIS)
        releaseBackground(sound) { saveDrill(drill) }
        endBlocks(completed = !early)
    }

    private fun launchRestLoop() {
        restJob?.cancel()
        restJob = engine {
            while (uiState.session.isDrillActive && uiState.session.isResting && uiState.session.restTimeRemaining > 0) {
                delay(1000L)
                background.running()
                uiState = uiState.copy(session = uiState.session.copy(restTimeRemaining = uiState.session.restTimeRemaining - 1))
            }
            if (uiState.session.isDrillActive && uiState.session.isResting && uiState.session.restTimeRemaining <= 0) {
                startNextSet(countdown = 0) // The rest itself was the countdown.
            }
        }
    }

    /** Starts the next set early. The player is at the phone, so they get the time to put it away. */
    fun skipRest() = startNextSet(countdown = settings().resumeCountdownSeconds)

    private fun startNextSet(countdown: Int) {
        val session = uiState.session
        if (!session.isDrillActive || !session.isResting) return
        restJob?.cancel()
        if (session.isPaused) runStartedAt = now()
        uiState = uiState.copy(
            session = DrillRules.beginNextSet(session, uiState.config).copy(isPaused = false, finished = null)
        )
        background.running()
        // Beeps are calls; with a countdown its ticks say that the set is coming.
        val set = uiState.session.currentSet
        launchSet(if (set == 1) CuePhrases.GET_READY else CuePhrases.set(set), beep = countdown == 0, countdown)
    }

    companion object {
        private const val SPEED_PUBLISH_INTERVAL_MS = 150L
        private const val BEEP_MILLIS = 150L
        /** Lets the last sound finish before the service stops. */
        private const val SOUND_TAIL_MILLIS = 200L
        /** A drill left running this long without being touched pauses itself, so it can't drain the battery. */
        const val MAX_RUN_MILLIS = 3L * 60 * 60 * 1000
        /** Pace bounds for the focus drill, matching the setup screen's pace control. */
        const val MIN_INTERVAL_SECONDS = 0.6f
        const val MAX_INTERVAL_SECONDS = 10f
    }
}
