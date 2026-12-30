package com.example.badmintonbuddy

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

/** Runs the real drill engine on virtual time, with recorded sounds instead of a speaker. */
@OptIn(ExperimentalCoroutinesApi::class)
class DrillSessionControllerTest {
    private data class Sound(val at: Long, val name: String, val left: Float = 1f, val right: Float = 1f)

    private class Harness(
        val scope: TestScope,
        var options: DrillCueSettings = DrillCueSettings(),
        val canSpeak: Boolean = true,
        seed: Int = 1,
        /** None by default, so the other tests' times start at Start. */
        countdown: Int = 0
    ) : DrillSounds, DrillBackground {
        val sounds = mutableListOf<Sound>()
        val ducked = mutableListOf<Boolean>()
        val hold = mutableListOf<String>()
        val savedDrills = mutableListOf<FinishedDrill>()
        /** Reps of each saved drill. */
        val saved get() = savedDrills.map { it.totalReps }
        val savedExtras get() = savedDrills.map { it.extras }
        var audio = true
        var sensorOn = false
        var motion: (Float, Long) -> Unit = { _, _ -> }
        var speed: (Float) -> Unit = {}
        var pulse: () -> Unit = {}
        var history: List<Map<CourtDirection, CornerSpeed>> = emptyList()
        var failOnPlay = false
        var prepareGate: CompletableDeferred<Unit>? = null

        override val spokenSupported = true
        override val clipsVersion: StateFlow<Int> = MutableStateFlow(0)
        override suspend fun prepare(packs: Set<CuePack>): Boolean { prepareGate?.await(); return canSpeak }
        override suspend fun refresh(packs: Set<CuePack>) = prepare(packs)
        override fun prepareTick() = Unit
        override fun clipMillis(phrase: CuePhrase): Long? = if (canSpeak) CLIP else null
        override fun play(phrase: CuePhrase, left: Float, right: Float, lowerMusic: Boolean): Boolean {
            if (failOnPlay) error("speaker broke")
            sounds += Sound(scope.currentTime, phrase.text, left, right)
            ducked += lowerMusic
            return true
        }
        override fun beep() { sounds += Sound(scope.currentTime, "beep") }
        override fun tick() { sounds += Sound(scope.currentTime, "tick") }
        override fun stop() = Unit
        var bluetooth = false
        override fun playsOverBluetooth() = bluetooth

        override val unavailableMessage: String? = null
        private fun mark(what: String) { if (hold.lastOrNull() != what) hold += what }
        override fun running() = mark("running")
        override fun paused() = mark("paused")
        override fun ended() = mark("ended")

        val controller = DrillSessionController(
            scope = scope.backgroundScope,
            cues = DrillCues(this, { options }, { audio }),
            sensor = object : DrillMotionSensor {
                override val isAvailable = true
                // Offset from the engine's clock, so mixing the two up would fail.
                override fun clockMillis() = scope.currentTime + CLOCK_OFFSET
                override fun start(onPulse: () -> Unit, onSpeed: (Float) -> Unit, onMotion: (Float, Long) -> Unit) {
                    sensorOn = true
                    motion = onMotion
                    speed = onSpeed
                    pulse = onPulse
                }
                override fun stop() { sensorOn = false }
            },
            background = this,
            settings = { options.copy(countdownSeconds = countdown) },
            saveDrill = { savedDrills += it },
            recentSpeeds = { history },
            now = { scope.currentTime },
            random = Random(seed)
        )
        val session get() = controller.uiState.session
        /** What the summary shows. */
        val result get() = session.finished!!

        fun start(config: DrillConfig) {
            controller.updateConfig { config }
            controller.toggleDrill()
            scope.runCurrent()
        }

        fun advance(millis: Long) { scope.advanceTimeBy(millis); scope.runCurrent() }

        /** Runs the drill with a player who starts moving [reactionMillis] after each new cue on screen, for 300 ms. */
        fun play(
            millis: Long,
            reactionMillis: Long,
            fakes: Boolean = false,
            movesFor: Set<CourtDirection> = CourtDirection.ALL.toSet(),
            speedTo: (CourtDirection) -> Float = { 2f }
        ) {
            var cueAt = -10_000L
            var shown = -1 to false
            repeat((millis / 20).toInt()) {
                advance(20)
                val now = session.totalCompletedReps to session.isFakeActive
                if (now != shown && session.currentDirection != null && (!session.isFakeActive || fakes) &&
                    session.currentDirection in movesFor
                ) cueAt = scope.currentTime
                shown = now
                val moving = scope.currentTime - cueAt in reactionMillis..reactionMillis + 300
                motion(if (moving) 6f else 0.2f, scope.currentTime + CLOCK_OFFSET)
                speed(session.currentDirection?.takeIf { moving }?.let(speedTo) ?: 0f)
            }
        }

        fun named(name: String) = sounds.filter { it.name == name }
        val calls get() = sounds.filter { s -> CourtDirection.entries.any { CuePhrases.spokenName(it) == s.name } }
    }

    private companion object { const val CLIP = 600L; const val CLOCK_OFFSET = 5_000_000L }

    private val reps3 = DrillConfig(targetReps = 3, intervalSeconds = 2f)

    @Test
    fun beepDrillKeepsItsOriginalTiming() = runTest {
        val h = Harness(this)
        h.start(reps3)
        h.advance(20_000)
        // Cues at 800, 2800, 4800; one interval after the last, the completion beep.
        assertEquals(listOf(800L, 2_800L, 4_800L, 6_800L), h.named("beep").map { it.at })
        assertEquals(4, h.sounds.size)
        assertNotNull(h.session.finished)
        assertFalse(h.session.isDrillActive)
        assertFalse(h.session.spokenCalls)
        assertEquals(listOf(3), h.saved)
        assertEquals(listOf("running", "ended"), h.hold)
        assertFalse(h.sensorOn)
    }

    @Test
    fun aDrillCountsDownToItsFirstCall() = runTest {
        val h = Harness(this, countdown = 5)
        h.start(reps3)
        val shown = (0 until 5).map { h.session.countdownSeconds.also { h.advance(1_000) } }
        assertEquals(listOf<Int?>(5, 4, 3, 2, 1), shown)
        assertNull(h.session.countdownSeconds)
        assertEquals(1, h.session.currentSetReps, "the first call comes as the count ends")
        h.advance(20_000)
        assertEquals(listOf(1_000L, 2_000L, 3_000L, 4_000L), h.named("tick").map { it.at })
        assertEquals(listOf(5_000L, 7_000L, 9_000L, 11_000L), h.named("beep").map { it.at })
        assertEquals(6L, h.savedExtras.single().activeSeconds, "the countdown isn't drilling time")
    }

    @Test
    fun theCountIsSpokenWithCornerNamesAndTicksWithNumbers() = runTest {
        val names = Harness(this, DrillCueSettings(cueStyle = CueStyle.CORNER_NAMES), countdown = 5)
        names.start(reps3)
        names.advance(4_900)
        assertEquals(listOf("Get ready", "Four", "Three", "Two", "One"), names.sounds.map { it.name })
        names.advance(200)
        assertEquals(names.sounds.first().at + 5_000, names.calls.first().at)

        val numbers = Harness(this, DrillCueSettings(cueStyle = CueStyle.NUMBERS), countdown = 5)
        numbers.start(reps3)
        numbers.advance(4_900)
        assertEquals(listOf("Get ready", "tick", "tick", "tick", "tick"), numbers.sounds.map { it.name }, "a number would sound like a corner")
    }

    @Test
    fun aLongCountdownIsQuietAtFirstAndKeepsTheSplitStepTick() = runTest {
        val h = Harness(this, DrillCueSettings(splitStepEnabled = true, splitStepLeadMillis = 300), countdown = 8)
        h.start(reps3)
        h.advance(8_500)
        assertEquals(listOf(3_000L, 4_000L, 5_000L, 6_000L, 7_000L, 7_700L), h.named("tick").map { it.at })
        assertEquals(listOf(8_000L), h.named("beep").map { it.at })
    }

    @Test
    fun carryingOnByHandCountsThreeSeconds() = runTest {
        val h = Harness(this, DrillCueSettings(cueStyle = CueStyle.CORNER_NAMES), countdown = 5)
        h.start(reps3.copy(totalSets = 3))
        h.advance(2_500)
        h.controller.togglePause() // during the first countdown
        assertNull(h.session.countdownSeconds)
        h.advance(60_000)
        assertTrue(h.calls.isEmpty(), "a paused countdown stays paused")

        h.controller.togglePause()
        runCurrent()
        val resumed = currentTime
        assertEquals(3, h.session.countdownSeconds)
        h.advance(3_100)
        assertEquals(listOf("Resuming", "Two", "One"), h.sounds.filter { it.at >= resumed }.map { it.name }.dropLast(1))
        assertEquals(resumed + 3_000, h.calls.single().at)

        h.advance(6_000)
        assertTrue(h.session.isResting)
        h.controller.skipRest()
        runCurrent()
        val skipped = currentTime
        assertEquals(3, h.session.countdownSeconds)
        h.advance(3_100)
        assertEquals(skipped + 3_000, h.calls.last().at)

        h.advance(6_000)
        assertTrue(h.session.isResting)
        h.advance(15_000)
        assertNull(h.session.countdownSeconds, "a rest that runs out needs no second countdown")
        h.advance(1_100)
        assertEquals(3 to 1, h.session.currentSet to h.session.currentSetReps)
    }

    @Test
    fun nothingCountsDuringTheCountdown() = runTest {
        val h = Harness(this, countdown = 5)
        h.start(DrillConfig(goalMode = DrillGoalMode.TIME, targetDurationSeconds = 30))
        repeat(4) {
            h.pulse()
            h.speed(3f)
            h.advance(1_000)
        }
        assertEquals(0, h.session.movementPulses)
        assertEquals(0f, h.session.currentSpeedMs)
        assertEquals(30, h.session.timeRemainingSeconds)
        assertEquals("Footwork drill starting", drillNotificationText(h.controller.uiState).title)
        h.advance(3_000)
        assertEquals(28, h.session.timeRemainingSeconds, "the clock starts with the first call")

        val ended = Harness(this, countdown = 5)
        ended.start(reps3)
        ended.advance(2_000)
        ended.controller.endDrill()
        ended.advance(10_000)
        assertTrue(ended.saved.isEmpty() && ended.named("beep").isEmpty())
        assertNull(ended.session.countdownSeconds)
        assertEquals("ended", ended.hold.last())
    }

    @Test
    fun theTickComesBeforeEveryCueWithoutMovingIt() = runTest {
        val h = Harness(this, DrillCueSettings(splitStepEnabled = true, splitStepLeadMillis = 300))
        h.start(reps3)
        h.advance(20_000)
        assertEquals(listOf(800L, 2_800L, 4_800L, 6_800L), h.named("beep").map { it.at })
        assertEquals(listOf(500L, 2_500L, 4_500L), h.named("tick").map { it.at }, "none before the end of the set")
    }

    @Test
    fun aSpokenDrillAnnouncesSetsAndRest() = runTest {
        val h = Harness(this, DrillCueSettings(cueStyle = CueStyle.CORNER_NAMES))
        h.start(reps3.copy(totalSets = 2))
        assertTrue(h.session.spokenCalls)
        h.advance(60_000)
        assertEquals(
            listOf("Get ready", "Rest. 15 seconds", "Set 2", "Drill complete"),
            h.sounds.map { it.name } - h.calls.map { it.name }.toSet()
        )
        assertEquals(6, h.calls.size)
        assertTrue(h.named("beep").isEmpty())
        assertTrue(h.ducked.all { it })
        // Set 2 is called 15 s after the rest starts, and the next cue waits for the words to finish.
        val set2 = h.named("Set 2").single().at
        assertEquals(h.named("Rest. 15 seconds").single().at + 15_000, set2)
        assertTrue(h.calls[3].at >= set2 + CLIP)
    }

    @Test
    fun fakeCallsAreSpokenThenTheRealOne() = runTest {
        val h = Harness(this, DrillCueSettings(cueStyle = CueStyle.CORNER_NAMES, splitStepEnabled = true), seed = 5)
        h.start(DrillConfig(targetReps = 40, intervalSeconds = 2f, fakeCuesEnabled = true, fakeDurationMs = 300))
        h.advance(200_000)
        assertEquals(listOf(40), h.saved)
        val fakes = h.calls.size - 40
        assertTrue(fakes > 0, "this seed includes fakes")
        assertEquals(40, h.named("tick").size, "one tick per cue, before the fake when there is one")
        val pairs = h.calls.zipWithNext().filter { (a, b) -> b.at - a.at == CLIP }
        assertEquals(fakes, pairs.size, "the fake is heard in full, then the real call")
        assertTrue(pairs.all { (fake, real) -> fake.name != real.name })
        pairs.forEach { (fake, _) -> assertTrue(h.named("tick").any { it.at == fake.at - 250 }) }
    }

    @Test
    fun withShotsOnAFakeNamesOneTooOnScreenButNotAloud() = runTest {
        val h = Harness(this, DrillCueSettings(cueStyle = CueStyle.CORNER_NAMES, callShots = true), seed = 5)
        h.start(DrillConfig(targetReps = 40, intervalSeconds = 2f, fakeCuesEnabled = true, fakeDurationMs = 300))
        var fakes = 0
        repeat(900) {
            h.advance(100)
            val session = h.session
            if (session.isFakeActive) {
                fakes++
                assertTrue(session.currentShot in ShotType.forCorner(session.currentDirection!!), "no blank line to give it away")
                assertEquals(CuePhrases.spokenName(session.currentDirection), h.sounds.last().name, "the voice says the corner only")
            }
        }
        assertTrue(fakes > 0, "this seed includes fakes")
        assertEquals(listOf(40), h.saved)
    }

    @Test
    fun aFakeReadsLikeTheCallThatFollowsUnlessItIsMarked() {
        val config = DrillConfig(targetReps = 20, totalSets = 3, fakeCuesEnabled = true)
        val before = DrillSessionState(isDrillActive = true, currentSet = 2, currentSetReps = 4, currentDirection = CourtDirection.BACK_LEFT)
        val fake = before.copy(isFakeActive = true, currentDirection = CourtDirection.FRONT_LEFT)
        val real = before.copy(currentSetReps = 5)
        assertEquals("SET 2/3 • REP 5/20", drillStatus(real, config, markFakes = false))
        assertEquals(drillStatus(real, config, markFakes = false), drillStatus(fake, config, markFakes = false))
        assertEquals(drillProgress(real, config, markFakes = false), drillProgress(fake, config, markFakes = false))
        val endless = config.copy(goalMode = DrillGoalMode.CONTINUOUS)
        assertEquals("SET 2 • REP #5", drillStatus(fake, endless, markFakes = false))

        assertEquals("FAKE CUE", drillStatus(fake, config, markFakes = true))
        assertEquals(4f / 20, drillProgress(fake, config, markFakes = true), "a marked fake doesn't count")
        assertEquals("SET 2/3 • REP 5/20", drillStatus(real, config, markFakes = true))
    }

    @Test
    fun numbersAndEarPanningFollowTheCorner() = runTest {
        val h = Harness(this, DrillCueSettings(cueStyle = CueStyle.NUMBERS, earPanning = true, lowerMusic = false))
        h.start(DrillConfig(targetReps = 1, selectedDirections = setOf(CourtDirection.BACK_LEFT)))
        h.advance(10_000)
        assertEquals(Sound(h.named("Five").single().at, "Five", 1f, 0f), h.named("Five").single())
        h.start(DrillConfig(targetReps = 1, selectedDirections = setOf(CourtDirection.FRONT_RIGHT)))
        h.advance(10_000)
        assertEquals(0f, h.named("Two").single().left)
        assertEquals(1f, h.named("Two").single().right)
        assertTrue(h.named("Get ready").all { it.left == 1f && it.right == 1f }, "announcements play in both ears")
        assertTrue(h.ducked.none { it })
        // One shared speaker in group mode: never panned.
        h.options = h.options.copy(groupMode = true)
        h.start(DrillConfig(targetReps = 1, selectedDirections = setOf(CourtDirection.MIDDLE_LEFT)))
        h.advance(10_000)
        assertEquals(1f, h.named("Three").single().right)
    }

    @Test
    fun failedRenderingFallsBackToBeepsAndSaysSoOnce() = runTest {
        val h = Harness(this, DrillCueSettings(cueStyle = CueStyle.CORNER_NAMES), canSpeak = false)
        h.start(reps3)
        h.advance(20_000)
        assertEquals(4, h.named("beep").size)
        assertFalse(h.session.spokenCalls)
        assertNotNull(h.controller.cues.notice.value)
        h.controller.cues.dismissNotice()
        h.start(reps3)
        h.advance(20_000)
        assertNull(h.controller.cues.notice.value, "only reported once")
        assertEquals(listOf(3, 3), h.saved)
    }

    @Test
    fun slowRenderingDelaysTheStartThenGivesUp() = runTest {
        val h = Harness(this, DrillCueSettings(cueStyle = CueStyle.CORNER_NAMES))
        h.prepareGate = CompletableDeferred()
        h.start(reps3)
        h.advance(5_000)
        assertTrue(h.sounds.isEmpty() && h.session.isDrillActive)
        h.advance(DrillCues.PREPARE_TIMEOUT_MILLIS)
        assertTrue(h.named("beep").isNotEmpty())
    }

    @Test
    fun pauseReleasesTheHoldAndResumeContinuesTheSet() = runTest {
        val h = Harness(this)
        h.start(reps3)
        h.advance(3_000)
        assertEquals(2, h.session.currentSetReps)
        h.controller.togglePause()
        h.advance(60_000)
        assertEquals(listOf("running", "paused"), h.hold)
        assertEquals(2, h.session.currentSetReps, "frozen")
        h.controller.togglePause()
        h.advance(20_000)
        assertEquals(listOf(3), h.saved)
        assertEquals(listOf("running", "paused", "running", "ended"), h.hold)
    }

    @Test
    fun endingWhilePausedOrRunningReleasesEverything() = runTest {
        val h = Harness(this)
        h.start(reps3)
        assertTrue(h.sensorOn)
        h.controller.onBack()
        assertTrue(h.session.isPaused)
        h.controller.onBack()
        h.advance(1_000)
        assertFalse(h.session.isDrillActive)
        assertFalse(h.sensorOn)
        assertEquals("ended", h.hold.last())
        assertTrue(h.saved.isEmpty(), "no reps, so nothing to save")
        assertNull(h.session.finished)
    }

    @Test
    fun aDrillEndedEarlyIsSavedWithWhatWasDone() = runTest {
        val h = Harness(this, DrillCueSettings(cueStyle = CueStyle.CORNER_NAMES))
        h.start(DrillConfig(targetReps = 20, totalSets = 3, intervalSeconds = 2f))
        h.play(9_000, reactionMillis = 400)
        assertEquals(5, h.session.totalCompletedReps)
        h.controller.endDrill()
        h.advance(5_000)
        val drill = h.savedDrills.single()
        assertEquals(h.result, drill, "the summary shows what was saved")
        assertEquals(5, drill.totalReps)
        assertEquals(1, drill.setsPlayed)
        assertTrue(drill.endedEarly)
        assertEquals(9L, drill.extras.activeSeconds)
        assertEquals(9_000L, drill.finishedAtMillis)
        assertTrue(drill.extras.speed!!.hasData && drill.extras.reactions!!.valid > 0)
        assertEquals("Drill ended", h.sounds.last().name)
        assertFalse(h.session.isDrillActive || h.sensorOn)
        assertEquals("ended", h.hold.last())

        h.controller.closeSummary()
        assertNull(h.session.finished)
    }

    @Test
    fun goAgainRepeatsTheDrillThatJustEnded() = runTest {
        val h = Harness(this)
        h.start(reps3)
        h.advance(20_000)
        h.controller.goAgain()
        h.advance(1_000)
        assertTrue(h.session.isDrillActive)
        assertNull(h.session.finished, "the summary gives way to the drill")
        h.advance(20_000)
        assertEquals(listOf(3, 3), h.saved)
        assertEquals(reps3, h.result.config)
    }

    @Test
    fun backClosesTheSummary() = runTest {
        val h = Harness(this)
        h.start(reps3)
        h.advance(20_000)
        assertNotNull(h.session.finished)
        h.controller.onBack()
        h.advance(1_000)
        assertNull(h.session.finished)
        assertFalse(h.session.isDrillActive)
        h.controller.goAgain()
        assertFalse(h.session.isDrillActive, "there is no drill to repeat")
    }

    @Test
    fun endlessDrillsAreSavedAndNeverEndEarly() = runTest {
        val h = Harness(this)
        h.start(DrillConfig(goalMode = DrillGoalMode.CONTINUOUS, intervalSeconds = 2f))
        h.advance(60_000)
        h.controller.endDrill()
        h.advance(1_000)
        val drill = h.savedDrills.single()
        assertEquals(30, drill.totalReps)
        assertFalse(drill.endedEarly, "it has no goal to miss")
        assertEquals(60L, drill.extras.activeSeconds)
    }

    @Test
    fun onlySetsThatStartedCount() = runTest {
        suspend fun setsAfter(millis: Long, countdown: Int = 0, then: (Harness) -> Unit = {}): Int {
            val h = Harness(this, countdown = countdown)
            h.start(reps3.copy(totalSets = 3))
            h.advance(millis)
            then(h)
            h.controller.endDrill()
            h.advance(1_000)
            return h.savedDrills.single().setsPlayed
        }
        assertEquals(1, setsAfter(3_000))
        assertEquals(1, setsAfter(8_000), "resting after the first set")
        assertEquals(2, setsAfter(25_000), "in the second")
        assertEquals(1, setsAfter(12_500, countdown = 5) { it.controller.skipRest(); it.advance(1_000) }, "the second was still counting down")
    }

    @Test
    fun aDrillEndedFromAPauseFinishedWhenItWasPaused() = runTest {
        val h = Harness(this)
        h.start(reps3)
        h.advance(3_000)
        h.controller.onBack()
        h.advance(3_600_000)
        h.controller.onBack()
        h.advance(1_000)
        val drill = h.savedDrills.single()
        assertEquals(3_000L, drill.finishedAtMillis, "an hour in a bag isn't training")
        assertEquals(3L, drill.extras.activeSeconds)
        assertEquals(2, drill.totalReps)
        // The next drill is timed on its own.
        h.start(reps3)
        h.advance(20_000)
        assertEquals(3_600_000L + 3_000 + 1_000 + 6_800, h.savedDrills.last().finishedAtMillis)
        assertFalse(h.savedDrills.last().endedEarly)
    }

    @Test
    fun anErrorInTheEngineEndsTheDrillAndReleasesTheHold() = runTest {
        val h = Harness(this, DrillCueSettings(cueStyle = CueStyle.CORNER_NAMES))
        h.start(reps3)
        h.failOnPlay = true
        h.advance(5_000)
        assertFalse(h.session.isDrillActive)
        assertFalse(h.sensorOn)
        assertEquals("ended", h.hold.last())
    }

    @Test
    fun aNewDrillIsNotReleasedByTheTailOfTheLast() = runTest {
        val h = Harness(this, DrillCueSettings(cueStyle = CueStyle.CORNER_NAMES))
        h.start(reps3)
        h.advance(1_000)
        h.controller.endDrill() // "Drill ended" is still playing…
        h.start(reps3) // …when the next one starts
        h.advance(3_000)
        assertEquals(listOf("running"), h.hold)
        assertTrue(h.session.isDrillActive)
        assertEquals(listOf(1), h.saved)
        assertNull(h.session.finished, "the new drill replaces the summary")
    }

    @Test
    fun aForgottenEndlessDrillPausesItself() = runTest {
        val h = Harness(this)
        h.start(DrillConfig(goalMode = DrillGoalMode.CONTINUOUS, intervalSeconds = 10f))
        h.advance(DrillSessionController.MAX_RUN_MILLIS - 60_000)
        assertFalse(h.session.isPaused)
        h.advance(120_000)
        assertTrue(h.session.isPaused)
        assertEquals("paused", h.hold.last())
    }

    @Test
    fun groupModeLeavesTheSensorOff() = runTest {
        val h = Harness(this, DrillCueSettings(groupMode = true))
        h.start(reps3)
        assertFalse(h.sensorOn)
        assertFalse(h.session.movementSensorActive)
        h.advance(20_000)
        assertNull(h.result.extras.speed)
    }

    @Test
    fun audioOffIsSilentAndResetForgetsTheSetup() = runTest {
        val h = Harness(this, DrillCueSettings(cueStyle = CueStyle.NUMBERS, splitStepEnabled = true))
        h.audio = false
        h.start(reps3)
        h.advance(3_000)
        assertTrue(h.sounds.isEmpty())
        assertEquals(2, h.session.currentSetReps)
        h.controller.reset()
        h.advance(10)
        assertEquals(FootworkUiState(), h.controller.uiState)
        assertEquals("ended", h.hold.last())
    }

    @Test
    fun timedSetsStillEndOnTheClock() = runTest {
        val h = Harness(this)
        h.start(DrillConfig(goalMode = DrillGoalMode.TIME, targetDurationSeconds = 15, totalSets = 2))
        h.advance(15_000)
        assertTrue(h.session.isResting)
        h.controller.skipRest()
        h.advance(15_000)
        assertNotNull(h.session.finished)
    }

    @Test
    fun notificationShowsProgress() {
        val config = DrillConfig(targetReps = 20, totalSets = 3)
        fun text(session: DrillSessionState) = drillNotificationText(FootworkUiState(config, session))
        val running = DrillSessionState(isDrillActive = true, currentSet = 2, currentSetReps = 5)
        assertEquals(DrillNotificationText("Footwork drill running", "Set 2 of 3 • Rep 5 of 20"), text(running))
        assertEquals("Footwork drill paused", text(running.copy(isPaused = true)).title)
        assertEquals(
            DrillNotificationText("Rest • 9 s", "Next: set 3 of 3"),
            text(running.copy(isResting = true, restTimeRemaining = 9))
        )
    }

    @Test
    fun liveProgressCountsAcrossSets() {
        val reps = DrillConfig(targetReps = 20, totalSets = 3)
        val running = DrillSessionState(isDrillActive = true, currentSet = 2, currentSetReps = 5)
        fun progress(config: DrillConfig, session: DrillSessionState) = DrillLiveProgress.of(FootworkUiState(config, session))
        assertEquals(DrillLiveProgress(sets = 3, perSet = 20, done = 25, chip = "5/20"), progress(reps, running))
        assertEquals("Paused", progress(reps, running.copy(isPaused = true))?.chip)
        assertEquals(DrillLiveProgress(3, 20, 40, "Rest"), progress(reps, running.copy(currentSetReps = 20, isResting = true)))
        assertEquals("100", progress(reps.copy(targetReps = 200), running.copy(currentSetReps = 100))?.chip, "100/200 is too long")

        val timed = DrillConfig(goalMode = DrillGoalMode.TIME, targetDurationSeconds = 90, totalSets = 2)
        assertEquals(DrillLiveProgress(2, 90, 115, "1:05"), progress(timed, running.copy(timeRemainingSeconds = 65)))
        assertNull(progress(reps.copy(goalMode = DrillGoalMode.CONTINUOUS), running), "Endless has no end to show")
    }

    @Test
    fun setupWarnsWhenCallsDoNotFitThePace() {
        val fast = DrillConfig(intervalSeconds = 0.6f)
        val warning = callPaceWarning(fast, DrillCueSettings(cueStyle = CueStyle.CORNER_NAMES)) { 700L }
        assertEquals("Calls will be cut off at this pace. Try Numbers, or slow the pace to 0.9 s or more.", warning)
        assertNull(callPaceWarning(fast, DrillCueSettings(cueStyle = CueStyle.NUMBERS)) { 400L })
        assertNull(callPaceWarning(fast, DrillCueSettings(cueStyle = CueStyle.BEEP)) { 700L })
        assertNull(callPaceWarning(fast, DrillCueSettings(cueStyle = CueStyle.CORNER_NAMES)) { null }, "not rendered yet")
        val onlyShort = fast.copy(selectedDirections = setOf(CourtDirection.FRONT_LEFT))
        assertNull(
            callPaceWarning(onlyShort, DrillCueSettings(cueStyle = CueStyle.CORNER_NAMES)) { if (it.text == "Front left") 400L else 900L },
            "only the selected corners count"
        )
        assertTrue(callPaceWarning(fast.copy(fakeCuesEnabled = true), DrillCueSettings(cueStyle = CueStyle.NUMBERS)) { 400L }!!.contains("fake cues"))
    }

    private val smashAndNet = DrillPattern(
        "user-1", "Mine", steps = listOf(
            PatternStep(CourtDirection.BACK_LEFT, ShotType.SMASH), PatternStep(CourtDirection.FRONT_RIGHT, ShotType.KILL),
            PatternStep(CourtDirection.MIDDLE_LEFT)
        )
    )

    @Test
    fun aPatternPlaysInOrderWithShotsAndRestartsEachSet() = runTest {
        val h = Harness(this, DrillCueSettings(cueStyle = CueStyle.CORNER_NAMES, callShots = true))
        h.start(DrillConfig(targetReps = 4, totalSets = 2, intervalSeconds = 2f, fakeCuesEnabled = true, pattern = smashAndNet))
        h.advance(100_000)
        val set = listOf("Back left, smash", "Front right, kill", "Middle left", "Back left, smash")
        val calls = h.sounds.map { it.name }.filter { name -> set.any { it == name } }
        assertEquals(set + set, calls, "in order, looping, no fakes, from the top in set 2")
        assertEquals(listOf(8), h.saved)
        assertNull(h.session.currentShot)
    }

    @Test
    fun aPausedPatternCarriesOnWithTheNextStep() = runTest {
        val h = Harness(this)
        h.start(DrillConfig(targetReps = 6, intervalSeconds = 2f, pattern = smashAndNet))
        h.advance(1_000)
        assertEquals(CourtDirection.BACK_LEFT, h.session.currentDirection)
        assertNull(h.session.currentShot, "shots are off by default")
        h.controller.togglePause()
        h.controller.togglePause()
        h.advance(900)
        assertEquals(CourtDirection.FRONT_RIGHT, h.session.currentDirection)
    }

    @Test
    fun callingShotsKeepsThePace() = runTest {
        val h = Harness(this, DrillCueSettings(callShots = true))
        h.start(reps3)
        h.advance(900)
        assertTrue(h.session.currentShot in ShotType.forCorner(h.session.currentDirection!!))
        h.advance(20_000)
        assertEquals(listOf(800L, 2_800L, 4_800L, 6_800L), h.named("beep").map { it.at })
    }

    @Test
    fun thePaceWarningCountsShotsAndPatterns() {
        val shots = DrillCueSettings(cueStyle = CueStyle.CORNER_NAMES, callShots = true)
        val config = DrillConfig(intervalSeconds = 1f)
        val lengths = { p: CuePhrase -> if (',' in p.text) 1_200L else 500L }
        assertNotNull(callPaceWarning(config, shots, lengths))
        assertNull(callPaceWarning(config, shots.copy(callShots = false), lengths))
        val noShots = smashAndNet.copy(steps = listOf(PatternStep(CourtDirection.BACK_LEFT)))
        assertNull(callPaceWarning(config.copy(pattern = noShots, fakeCuesEnabled = true), shots, lengths), "only the pattern's calls count")
    }

    @Test
    fun reactionsAreMeasuredSavedAndShown() = runTest {
        for (style in listOf(CueStyle.BEEP, CueStyle.NUMBERS)) {
            val h = Harness(this, DrillCueSettings(cueStyle = style))
            h.start(DrillConfig(targetReps = 6, intervalSeconds = 2f))
            h.play(20_000, reactionMillis = 400)
            val reactions = assertNotNull(h.result.extras.reactions)
            assertEquals(6, reactions.valid, "$style, the last cue included")
            assertTrue(reactions.medianMs!! in 380..420, "$style: ${reactions.medianMs}")
            assertEquals(0, reactions.anticipated + reactions.missed)
            assertEquals(reactions, h.savedExtras.single().reactions)
            assertNull(h.result.reactionExclusion)
        }
    }

    @Test
    fun standingStillIsAMissAndMovingOnFakesIsFooled() = runTest {
        val config = DrillConfig(targetReps = 40, intervalSeconds = 2f, fakeCuesEnabled = true, fakeDurationMs = 600)
        val still = Harness(this, seed = 5)
        still.start(config)
        still.play(90_000, reactionMillis = 1_000_000)
        val missed = assertNotNull(still.result.extras.reactions)
        assertEquals(40, missed.missed)
        assertEquals(0, missed.fakesFooled)
        assertTrue(missed.fakesShown > 0)

        val eager = Harness(this, seed = 5)
        eager.start(config)
        eager.play(90_000, reactionMillis = 300, fakes = true)
        val fooled = assertNotNull(eager.result.extras.reactions)
        assertEquals(missed.fakesShown, fooled.fakesShown)
        assertEquals(fooled.fakesShown, fooled.fakesFooled)
        assertEquals("Fake cues: fooled ${fooled.fakesFooled} of ${fooled.fakesShown}", fakeCueResult(fooled))
    }

    @Test
    fun bluetoothSoundTurnsReactionTimesOff() = runTest {
        val h = Harness(this)
        h.bluetooth = true
        h.start(reps3)
        h.play(20_000, 400)
        assertNull(h.result.extras.reactions)
        assertNull(h.savedExtras.single().reactions)
        assertEquals(ReactionExclusion.BLUETOOTH, h.result.reactionExclusion)
        assertNotNull(h.result.extras.speed, "speed doesn't depend on when the call is heard")

        val late = Harness(this)
        late.start(reps3)
        late.play(3_000, 400)
        late.bluetooth = true
        late.play(10_000, 400)
        assertEquals(ReactionExclusion.BLUETOOTH, late.result.reactionExclusion, "connected during the drill")

        val silent = Harness(this)
        silent.bluetooth = true
        silent.audio = false
        silent.start(reps3)
        silent.play(20_000, 400)
        assertEquals(3, silent.result.extras.reactions?.valid, "no sound, so nothing is delayed")
        assertNull(silent.result.reactionExclusion)
    }

    @Test
    fun groupModeSaysWhyThereAreNoReactionTimes() = runTest {
        val h = Harness(this, DrillCueSettings(groupMode = true))
        h.start(reps3)
        h.advance(20_000)
        assertNull(h.result.extras.reactions)
        assertEquals(ReactionExclusion.GROUP_MODE, h.result.reactionExclusion)
    }

    @Test
    fun smartModeUsesRecentSpeeds() = runTest {
        val slow = CourtDirection.BACK_LEFT
        val session = CourtDirection.entries.associateWith { CornerSpeed(2, if (it == slow) 1.0 else 3.0) }
        val h = Harness(this)
        h.history = List(4) { session }
        h.start(DrillConfig(targetReps = 600, intervalSeconds = 1f, smart = true))
        var hits = 0
        var last = 0
        repeat(610) {
            h.advance(1_000)
            if (h.session.totalCompletedReps != last && h.session.currentDirection == slow) hits++
            last = h.session.totalCompletedReps
        }
        assertTrue(hits / 600.0 in 0.27..0.40, "twice the even share, got $hits of 600")
    }

    @Test
    fun smartModeFollowsTheSpeedsOfThisDrill() = runTest {
        // Dillon's phone test: the left corners and Middle-Right.
        val left = setOf(CourtDirection.FRONT_LEFT, CourtDirection.MIDDLE_LEFT, CourtDirection.BACK_LEFT)
        val right = CourtDirection.MIDDLE_RIGHT
        fun share(smart: Boolean, seed: Int, movesFor: Set<CourtDirection>, speedTo: (CourtDirection) -> Float = { 2f }): Double {
            // Spoken calls, so every cue is on record. Smart mode goes by speed, which Bluetooth sound doesn't affect.
            val h = Harness(this, DrillCueSettings(cueStyle = CueStyle.CORNER_NAMES), seed = seed)
            h.bluetooth = true
            // Earlier drills had it as the quickest corner.
            h.history = List(10) { (left + right).associateWith { CornerSpeed(10, if (it == right) 4.0 else 2.0) } }
            h.start(DrillConfig(targetReps = 240, intervalSeconds = 2f, smart = smart, selectedDirections = left + right))
            h.play(500_000, 400, movesFor = movesFor, speedTo = speedTo)
            assertEquals(240, h.calls.size)
            return h.calls.drop(40).count { it.name == CuePhrases.spokenName(right) } / 200.0
        }
        for (seed in 1..3) {
            assertTrue(share(true, seed, left) in 0.36..0.52, "never moved for it, seed $seed: ${share(true, seed, left)}")
            val slowly = share(true, seed, left + right) { if (it == right) 0.8f else 2.4f }
            assertTrue(slowly in 0.36..0.52, "moved slowly, seed $seed: $slowly")
            assertTrue(share(false, seed, left) in 0.17..0.33, "Smart off, seed $seed")
        }
    }

    // --- Training plans ---

    private class PlanResult { var ends = 0; var completed: Boolean? = null; var drills = emptyList<FinishedDrill>() }

    private fun Harness.startBlocks(vararg drills: DrillConfig, rest: Int = 60) = PlanResult().also { result ->
        assertTrue(controller.startBlocks(drills.toList(), rest) { finished, completed ->
            result.ends++
            result.drills = finished
            result.completed = completed
        })
        scope.runCurrent()
    }

    private val twoSets = DrillConfig(targetReps = 2, totalSets = 2, intervalSeconds = 2f, restSeconds = 30)

    @Test
    fun planDrillsRunOneAfterTheOtherWithTheirOwnRests() = runTest {
        val h = Harness(this, DrillCueSettings(cueStyle = CueStyle.CORNER_NAMES))
        val setup = DrillConfig(targetReps = 77)
        h.controller.updateConfig { setup }
        val result = h.startBlocks(twoSets, reps3)
        h.advance(10_000)
        assertTrue(h.session.isResting)
        assertEquals(1, h.session.currentSet)
        assertTrue(h.session.restTimeRemaining in 20..30)
        assertEquals("REST • NEXT: SET 2/2", drillStatus(h.session, twoSets, markFakes = false))
        assertEquals("Next: drill 1 of 2 • set 2 of 2", drillNotificationText(h.controller.uiState).text)
        h.advance(35_000)
        assertTrue(h.session.isResting && h.session.isDrillActive)
        assertEquals(0, h.session.currentSet, "resting before set 1 of the next drill")
        assertEquals(BlockPosition(2, 2), h.session.block)
        assertEquals("REST • NEXT: DRILL 2/2", drillStatus(h.session, reps3, markFakes = false))
        assertEquals("PAUSED • NEXT: DRILL 2/2", drillStatus(h.session.copy(isPaused = true), reps3, markFakes = false))
        assertEquals("Next: drill 2 of 2", drillNotificationText(h.controller.uiState).text)
        assertEquals(reps3, h.controller.uiState.config)
        assertEquals(listOf(4), h.saved, "each drill is saved as it finishes")
        assertEquals(listOf("running"), h.hold, "the phone is held all the way through")
        assertTrue(h.sensorOn)
        h.advance(100_000)
        assertFalse(h.session.isDrillActive)
        assertEquals(listOf(4, 3), h.saved)
        assertEquals(listOf("running", "ended"), h.hold)
        assertFalse(h.sensorOn)
        assertEquals(1, result.ends)
        assertEquals(true, result.completed)
        assertEquals(listOf(4, 3), result.drills.map { it.totalReps })
        assertEquals(setup, h.controller.uiState.config, "the player's own setup is back")
        assertEquals(2, h.named("Rest").size, "between the sets, and between the drills")
        assertEquals(0, h.named("Rest. 15 seconds").size)
        val gap = h.calls[4].at - h.named("Rest").last().at
        assertTrue(gap in 60_000L..63_000L, "a minute between the drills, got $gap")
    }

    @Test
    fun aPlanSessionCanBePausedAndItsRestSkipped() = runTest {
        val h = Harness(this)
        val result = h.startBlocks(reps3, reps3)
        h.advance(8_000)
        assertTrue(h.session.isResting)
        h.controller.togglePause()
        h.advance(300_000)
        assertEquals(1, h.saved.size)
        h.controller.togglePause()
        h.advance(1_000)
        h.controller.skipRest()
        h.advance(3_000)
        assertEquals(1, h.session.currentSet)
        assertNull(h.session.finished, "the first drill's result makes way for the second drill")
        h.advance(20_000)
        assertEquals(true, result.completed)
        assertEquals(listOf(3, 3), h.saved)
    }

    @Test
    fun endingAPlanSessionEarlyReportsWhatWasPlayedOnce() = runTest {
        val h = Harness(this)
        val inTheRest = h.startBlocks(reps3, reps3)
        h.advance(20_000)
        h.controller.endDrill()
        h.advance(100_000)
        assertEquals(false, inTheRest.completed)
        assertEquals(listOf(3), inTheRest.drills.map { it.totalReps })
        assertEquals(listOf(3), h.saved)
        assertEquals("ended", h.hold.last())

        val midDrill = h.startBlocks(reps3, reps3)
        h.advance(3_000)
        h.controller.endDrill()
        h.advance(100_000)
        assertEquals(1 to false, midDrill.ends to midDrill.completed)
        assertTrue(midDrill.drills.single().endedEarly)
        assertFalse(h.session.isDrillActive, "the second drill doesn't start")

        h.start(reps3)
        h.advance(20_000)
        assertEquals(1, midDrill.ends, "an ordinary drill afterwards isn't part of the plan")
        assertEquals(1, inTheRest.ends)
    }

    @Test
    fun aPlanSessionDoesNotStartOverARunningDrill() = runTest {
        val h = Harness(this)
        h.start(reps3)
        assertFalse(h.controller.startBlocks(listOf(reps3), 60) { _, _ -> })
        assertFalse(Harness(this).controller.startBlocks(emptyList(), 60) { _, _ -> })
    }

    @Test
    fun callsAfterAFakeAreNotJudged() = runTest {
        val h = Harness(this)
        h.start(DrillConfig(targetReps = 40, intervalSeconds = 2f, fakeCuesEnabled = true))
        h.play(100_000, 300, movesFor = CourtDirection.ALL - CourtDirection.BACK_LEFT)
        val extras = h.savedExtras.single()
        val judged = extras.speed!!.judged
        assertEquals(40 - extras.reactions!!.fakesShown, judged.values.sumOf { it.calls })
        assertTrue(extras.reactions.fakesShown > 0)
        val missed = judged.getValue(CourtDirection.BACK_LEFT)
        assertEquals(0 to 0.0, missed.moved to missed.averageMs)
        assertTrue((judged - CourtDirection.BACK_LEFT).values.all { it.moved == it.calls && it.averageMs > 1.0 })
    }
}
