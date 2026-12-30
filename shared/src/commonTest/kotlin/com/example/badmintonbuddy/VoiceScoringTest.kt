package com.example.badmintonbuddy

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class VoiceScoringTest {
    private fun scoreboard(names: PlayerNames = PlayerNames().withName(0, "Dillon").withName(2, "Priya")) =
        ScorekeepingViewModel(repositoryProvider = { null }).apply {
            names.entries.forEachIndexed { i, name -> if (name.isNotEmpty()) setName(i, name) }
        }

    // ---------- applying commands (through the view model, like the buttons) ----------

    @Test
    fun addPointUsesTheNormalScoringAndConfirms() {
        val board = scoreboard()
        repeat(11) { board.addPoint(Side.A) }
        repeat(9) { board.addPoint(Side.B) }
        val outcome = VoiceScoring.apply(board, VoiceCommand.AddPoint(Side.A))
        assertEquals(12, board.score.pointsA)
        assertEquals("Point to Dillon — 12–9", outcome.message)
        assertTrue(outcome.undoable)
        assertEquals(Side.A, board.score.server, "rally winner serves next, as with a tap")
        val forB = VoiceScoring.apply(board, VoiceCommand.AddPoint(Side.B))
        assertEquals("Point to Priya — 10–12", forB.message, "the scorer's points come first")
    }

    @Test
    fun voiceAndTapsProduceIdenticalScoresThroughDeuceToTheCap() {
        val tapped = scoreboard()
        val spoken = scoreboard()
        // 29–29 then A takes the 30th point: the BWF cap ends the set.
        repeat(29) {
            tapped.addPoint(Side.A); tapped.addPoint(Side.B)
            VoiceScoring.apply(spoken, VoiceCommand.AddPoint(Side.A)); VoiceScoring.apply(spoken, VoiceCommand.AddPoint(Side.B))
        }
        assertEquals(tapped.score, spoken.score)
        assertEquals(29, spoken.score.pointsA)
        tapped.addPoint(Side.A)
        val outcome = VoiceScoring.apply(spoken, VoiceCommand.AddPoint(Side.A))
        assertEquals(tapped.score, spoken.score)
        assertEquals(listOf(FinishedSet(30, 29)), spoken.score.finishedSets)
        assertEquals("Point to Dillon — Dillon wins game 1, 30–29", outcome.message)
    }

    @Test
    fun deuceNeedsTwoClearPoints() {
        val board = scoreboard()
        repeat(20) { board.addPoint(Side.A); board.addPoint(Side.B) }
        VoiceScoring.apply(board, VoiceCommand.AddPoint(Side.A)) // 21–20: not yet
        assertTrue(board.score.finishedSets.isEmpty())
        VoiceScoring.apply(board, VoiceCommand.AddPoint(Side.A)) // 22–20
        assertEquals(listOf(FinishedSet(22, 20)), board.score.finishedSets)
    }

    @Test
    fun matchWinIsAnnouncedAndLaterPointCommandsAreIgnored() {
        val board = scoreboard()
        board.setBestOf(1)
        repeat(20) { board.addPoint(Side.B) }
        val win = VoiceScoring.apply(board, VoiceCommand.AddPoint(Side.B))
        assertTrue(board.score.finished)
        assertEquals("Point to Priya — Priya wins the game 21–0. Priya wins the match 1–0.", win.message)
        val after = board.score
        val ignored = VoiceScoring.apply(board, VoiceCommand.AddPoint(Side.A))
        assertEquals(VoiceScoring.MATCH_OVER, ignored.message)
        assertEquals(after, board.score)
        assertFalse(ignored.undoable)
        assertEquals(VoiceScoring.MATCH_OVER, VoiceScoring.apply(board, VoiceCommand.RemovePoint(Side.B)).message)
        assertEquals(after, board.score)
    }

    @Test
    fun removePointAndUndo() {
        val board = scoreboard()
        repeat(3) { board.addPoint(Side.B) }
        val removed = VoiceScoring.apply(board, VoiceCommand.RemovePoint(Side.B))
        assertEquals(2, board.score.pointsB)
        assertEquals("Point removed from Priya — 2–0", removed.message)
        val nothing = VoiceScoring.apply(board, VoiceCommand.RemovePoint(Side.A))
        assertEquals("Dillon has no points to remove in this game.", nothing.message)
        assertEquals(2, board.score.pointsB)
        val undone = VoiceScoring.apply(board, VoiceCommand.Undo)
        assertEquals(3, board.score.pointsB, "undo reverses the voice removal")
        assertTrue(undone.message.startsWith("Undone — Dillon 0 – 3 Priya"), undone.message)
    }

    @Test
    fun undoStepsBackIntoACompletedSet() {
        val board = scoreboard()
        repeat(21) { VoiceScoring.apply(board, VoiceCommand.AddPoint(Side.A)) }
        assertEquals(1, board.score.setsA)
        VoiceScoring.apply(board, VoiceCommand.Undo)
        assertEquals(0, board.score.setsA)
        assertEquals(20, board.score.pointsA)
        assertEquals("Nothing to undo.", VoiceScoring.apply(scoreboard(), VoiceCommand.Undo).message)
    }

    @Test
    fun switchServerReadScoreAndStop() {
        val board = scoreboard()
        val switched = VoiceScoring.apply(board, VoiceCommand.SwitchServer)
        assertEquals(Side.B, board.score.server)
        assertEquals("Server switched — Priya to serve", switched.message)
        board.addPoint(Side.A); board.addPoint(Side.A)
        val read = VoiceScoring.apply(board, VoiceCommand.ReadScore)
        assertEquals("Dillon 2 – 0 Priya • Game 1 • Games 0–0", read.message)
        assertEquals("Dillon 2, Priya 0. Dillon to serve.", read.speech)
        val scoreBefore = board.score
        val stop = VoiceScoring.apply(board, VoiceCommand.StopListening)
        assertTrue(stop.stopListening)
        assertEquals(scoreBefore, board.score)
    }

    @Test
    fun doublesRotationMatchesTaps() {
        val tapped = scoreboard(PlayerNames(listOf("Dillon", "Sam", "Priya", "Marcus")))
        val spoken = scoreboard(PlayerNames(listOf("Dillon", "Sam", "Priya", "Marcus")))
        tapped.setMatchType(MatchType.DOUBLES); spoken.setMatchType(MatchType.DOUBLES)
        listOf(Side.A, Side.A, Side.B, Side.A, Side.B, Side.B).forEach { side ->
            tapped.addPoint(side)
            VoiceScoring.apply(spoken, VoiceCommand.AddPoint(side))
            assertEquals(tapped.score, spoken.score)
        }
        assertEquals("Point to Team A — 4–3", VoiceScoring.apply(spoken, VoiceCommand.AddPoint(Side.A)).message)
    }

    @Test
    fun tiedScoresAreSpokenTheBadmintonWay() {
        val board = scoreboard()
        repeat(10) { board.addPoint(Side.A); board.addPoint(Side.B) }
        assertEquals("10 all. Priya to serve.", VoiceScoring.spokenScore(board.score, board.names))
    }

    @Test
    fun helpPhrasesUseCurrentNames() {
        val phrases = VoiceScoring.helpPhrases(PlayerNames().withName(0, "Dillon").withName(2, "Priya"), MatchType.SINGLES)
            .flatMap { it.second }
        assertTrue("“Point to Dillon”" in phrases)
        assertTrue("“Remove point from Priya”" in phrases)
        val defaults = VoiceScoring.helpPhrases(PlayerNames(), MatchType.DOUBLES).flatMap { it.second }
        assertTrue("“Point to Team A”" in defaults)
        // Every example phrase is one the parser understands.
        val names = PlayerNames().withName(0, "Dillon").withName(2, "Priya")
        VoiceScoring.helpPhrases(names, MatchType.SINGLES).flatMap { it.second }.forEach { phrase ->
            val text = phrase.trim('“', '”')
            assertTrue(parseScoreCommand(listOf(text), names, MatchType.SINGLES) != null, text)
        }
    }

    // ---------- retry policy ----------

    @Test
    fun silenceRestartsQuicklyInContinuousModeButEndsASingleCommand() {
        val policy = VoiceRetryPolicy()
        repeat(20) {
            assertEquals(VoiceRetryPolicy.Decision.Retry(VoiceRetryPolicy.QUIET_RESTART_MILLIS), policy.onError(VoiceErrorKind.NO_MATCH, continuous = true))
            assertEquals(VoiceRetryPolicy.Decision.Retry(VoiceRetryPolicy.QUIET_RESTART_MILLIS), policy.onError(VoiceErrorKind.SPEECH_TIMEOUT, continuous = true))
        }
        assertEquals(VoiceRetryPolicy.Decision.Stop(VoiceRetryPolicy.NOTHING_HEARD), policy.onError(VoiceErrorKind.NO_MATCH, continuous = false))
    }

    @Test
    fun transientErrorsRecoverSilentlyForeverWithACappedBackoff() {
        val policy = VoiceRetryPolicy()
        val delays = (1..12).map { i ->
            val kind = listOf(VoiceErrorKind.BUSY, VoiceErrorKind.CLIENT, VoiceErrorKind.AUDIO, VoiceErrorKind.OTHER)[i % 4]
            assertIs<VoiceRetryPolicy.Decision.Retry>(policy.onError(kind, continuous = true), "continuous listening never gives up on $kind").delayMillis
        }
        assertEquals(listOf(500L, 1000L, 2000L, 4000L), delays.take(4))
        assertTrue(delays.drop(4).all { it == VoiceRetryPolicy.MAX_BACKOFF_MILLIS })
        // A single command does give up, with a message.
        val single = VoiceRetryPolicy()
        single.onError(VoiceErrorKind.BUSY, false)
        single.onError(VoiceErrorKind.BUSY, false)
        assertEquals(VoiceRetryPolicy.Decision.Stop(VoiceRetryPolicy.TRY_AGAIN_MESSAGE), single.onError(VoiceErrorKind.BUSY, false))
    }

    @Test
    fun aRecogniserThatKeepsNeedingANetworkStops() {
        val policy = VoiceRetryPolicy()
        assertEquals(VoiceRetryPolicy.Decision.Retry(500), policy.onError(VoiceErrorKind.NETWORK, true))
        assertEquals(VoiceRetryPolicy.Decision.Retry(1000), policy.onError(VoiceErrorKind.NETWORK, true))
        assertEquals(VoiceRetryPolicy.Decision.Stop(VoiceRetryPolicy.NO_OFFLINE_MODEL_MESSAGE), policy.onError(VoiceErrorKind.NETWORK, true))
        val recovered = VoiceRetryPolicy()
        recovered.onError(VoiceErrorKind.NETWORK, true)
        recovered.onError(VoiceErrorKind.NETWORK, true)
        recovered.reset() // a phrase was recognised in between
        assertIs<VoiceRetryPolicy.Decision.Retry>(recovered.onError(VoiceErrorKind.NETWORK, true))
    }

    @Test
    fun hopelessErrorsStopAtOnce() {
        assertEquals(VoiceRetryPolicy.Decision.Stop(VoiceRetryPolicy.NO_PERMISSION_MESSAGE), VoiceRetryPolicy().onError(VoiceErrorKind.NO_PERMISSION, true))
        assertEquals(VoiceRetryPolicy.Decision.Stop(VoiceRetryPolicy.NO_RECOGNIZER_MESSAGE), VoiceRetryPolicy().onError(VoiceErrorKind.NO_RECOGNIZER, true))
    }

    @Test
    fun androidErrorCodesMap() {
        assertEquals(VoiceErrorKind.NETWORK, VoiceErrorKind.fromAndroidCode(1))
        assertEquals(VoiceErrorKind.NETWORK, VoiceErrorKind.fromAndroidCode(2))
        assertEquals(VoiceErrorKind.SPEECH_TIMEOUT, VoiceErrorKind.fromAndroidCode(6))
        assertEquals(VoiceErrorKind.NO_MATCH, VoiceErrorKind.fromAndroidCode(7))
        assertEquals(VoiceErrorKind.BUSY, VoiceErrorKind.fromAndroidCode(8))
        assertEquals(VoiceErrorKind.NO_PERMISSION, VoiceErrorKind.fromAndroidCode(9))
        assertEquals(VoiceErrorKind.LANGUAGE_UNAVAILABLE, VoiceErrorKind.fromAndroidCode(13))
        assertEquals(VoiceErrorKind.OTHER, VoiceErrorKind.fromAndroidCode(99))
    }

    // ---------- controller ----------

    private class FakeInput(override var unavailableReason: String? = null) : VoiceInput {
        val calls = mutableListOf<String>()
        var listening = false
        override fun start(continuous: Boolean) { calls += if (continuous) "start-continuous" else "start-once"; listening = true }
        override fun stop() { calls += "stop"; listening = false }
        override fun setAppSpeaking(speaking: Boolean) { calls += if (speaking) "app-speaking" else "app-quiet" }
        override fun destroy() { calls += "destroy"; listening = false }
    }

    private class FakeSpeech : SpeechEngine {
        val spoken = mutableListOf<String>()
        var finish: (() -> Unit)? = null
        var shutDown = false
        override val isSupported = true
        override fun speak(chunks: List<String>, onFinished: () -> Unit) { spoken += chunks.joinToString(" "); finish = onFinished }
        override fun stop() { finish = null }
        override fun shutdown() { shutDown = true }
    }

    private class Rig(speak: Boolean = true, unavailable: String? = null, val board: ScorekeepingViewModel = newBoard()) {
        val input = FakeInput(unavailable)
        val speech = FakeSpeech()
        var speakSetting = speak
        var now = 1_000L
        val controller = VoiceScoringController(board, { input }, speech, { speakSetting }, clock = { now })

        /** The screen is visible with the microphone allowed, as after ON_START. */
        fun visible(): Rig = apply { controller.onForeground(micAllowed = true) }

        companion object {
            fun newBoard() = ScorekeepingViewModel(repositoryProvider = { null }).apply { setName(0, "Dillon"); setName(2, "Priya") }
        }
    }

    @Test
    fun spokenConfirmationKeepsTheMicrophoneOpen() {
        val rig = Rig().visible()
        rig.controller.setEnabled(true)
        rig.controller.onResults(listOf("point to Dillon"))
        assertEquals(1, rig.board.score.pointsA)
        assertTrue(rig.controller.speaking)
        assertTrue(rig.input.listening, "the session stays open while the confirmation is spoken")
        assertTrue(rig.controller.listening)
        assertEquals("Point to Dillon. Dillon 1, Priya 0. Dillon to serve.", rig.speech.spoken.single())
        rig.speech.finish!!.invoke()
        assertFalse(rig.controller.speaking)
        assertEquals(listOf("start-continuous", "app-speaking", "app-quiet"), rig.input.calls, "never stopped or restarted")
    }

    @Test
    fun resultsWhileSpeakingAndInTheGracePeriodAreDroppedThenApplied() {
        val rig = Rig().visible()
        rig.controller.setEnabled(true)
        rig.controller.onResults(listOf("point to Dillon"))
        assertEquals(1, rig.board.score.pointsA)
        // The app hears its own confirmation while speaking: ignored.
        rig.controller.onResults(listOf("point to Dillon Dillon 1 Priya 0 Dillon to serve"))
        rig.controller.onResults(listOf("undo"))
        assertEquals(1, rig.board.score.pointsA)
        rig.now = 5_000L
        rig.speech.finish!!.invoke()
        // Still inside the grace period after speech ends: ignored.
        rig.now = 5_000L + VoiceScoringController.ECHO_GRACE_MILLIS - 1
        rig.controller.onResults(listOf("point to Dillon"))
        assertEquals(1, rig.board.score.pointsA)
        assertEquals("Point to Dillon — 1–0", rig.controller.feedback?.message, "dropped results don't replace the confirmation")
        // After the grace period: applied.
        rig.now = 5_000L + VoiceScoringController.ECHO_GRACE_MILLIS
        rig.controller.onResults(listOf("point to Priya"))
        assertEquals(1, rig.board.score.pointsB)
    }

    @Test
    fun intervalIsAnnouncedWithTheConfirmationInsideTheIgnoreWindow() {
        val board = ScorekeepingViewModel(repositoryProvider = { null }, initialConfig = ScoreConfig.STANDARD_15, clock = { 0L })
            .apply { setName(0, "Dillon"); setName(2, "Priya"); repeat(7) { addPoint(Side.A) } }
        val rig = Rig(board = board).visible()
        rig.controller.setEnabled(true)
        rig.controller.onResults(listOf("point to Dillon"))
        assertEquals(8, board.score.pointsA)
        assertEquals("Point to Dillon. Dillon 8, Priya 0. Dillon to serve. Interval.", rig.speech.spoken.single())
        assertTrue(rig.controller.speaking)
        // The app hearing its own "Interval" is ignored while speaking and during the grace period...
        rig.controller.onResults(listOf("interval point to Priya"))
        rig.speech.finish!!.invoke()
        rig.controller.onResults(listOf("point to Priya"))
        assertEquals(0, board.score.pointsB)
        // ...and the screen's announce() for the same prompt doesn't say it twice.
        rig.controller.announce(board.prompt!!)
        assertEquals(1, rig.speech.spoken.size)
    }

    @Test
    fun tappedPromptIsSpokenOnlyWithVoiceScoringAndConfirmationsOn() {
        val board = ScorekeepingViewModel(repositoryProvider = { null }, initialConfig = ScoreConfig.STANDARD_15, clock = { 0L })
        val rig = Rig(board = board).visible()
        repeat(15) { board.addPoint(Side.B) } // game over: change ends + break
        rig.controller.announce(board.prompt!!)
        assertTrue(rig.speech.spoken.isEmpty(), "voice scoring is off")

        rig.controller.setEnabled(true)
        rig.speakSetting = false
        repeat(8) { board.addPoint(Side.A) }
        rig.controller.announce(board.prompt!!)
        assertTrue(rig.speech.spoken.isEmpty(), "spoken confirmations are off")

        rig.speakSetting = true
        board.undo(); board.addPoint(Side.B); board.addPoint(Side.A) // 8–1: a fresh interval
        rig.controller.announce(board.prompt!!)
        assertEquals(listOf("Interval."), rig.speech.spoken)
        assertTrue(rig.controller.speaking, "spoken through the confirmation path, so the recogniser ignores it")
        rig.controller.onResults(listOf("point to Priya"))
        assertEquals(1, board.score.pointsB)
    }

    @Test
    fun noSpeechWhenTheSettingIsOffExceptForReadScore() {
        val rig = Rig(speak = false).visible()
        rig.controller.setEnabled(true)
        rig.controller.onResults(listOf("point to Priya"))
        assertTrue(rig.speech.spoken.isEmpty())
        assertEquals("Point to Priya — 1–0", rig.controller.feedback?.message)
        rig.controller.onResults(listOf("what's the score"))
        assertEquals(1, rig.speech.spoken.size, "asking for the score always answers aloud")
    }

    @Test
    fun unparsedSpeechShowsWhatWasHeardAndChangesNothing() {
        val rig = Rig().visible()
        rig.controller.setEnabled(true)
        val before = rig.board.score
        rig.controller.onResults(listOf("nice shot", "mice shot"))
        assertEquals(before, rig.board.score)
        assertEquals("Didn't catch that: “nice shot”", rig.controller.feedback?.message)
        assertTrue(rig.controller.feedback!!.isError)
        assertTrue(rig.speech.spoken.isEmpty())
        // An empty segment (silence) in continuous listening shows nothing.
        rig.controller.dismissFeedback()
        rig.controller.onResults(listOf(""))
        rig.controller.onResults(emptyList())
        assertNull(rig.controller.feedback)
    }

    @Test
    fun secondAlternativeIsUsedWhenTheFirstDoesNotParse() {
        val rig = Rig(speak = false).visible()
        rig.controller.setEnabled(true)
        rig.controller.onResults(listOf("pointy pre are", "point to Priya"))
        assertEquals(1, rig.board.score.pointsB)
    }

    @Test
    fun singleCommandModeStopsAfterOnePhrase() {
        val rig = Rig(speak = false).visible()
        rig.controller.listenOnce()
        assertTrue(rig.controller.singleCommand)
        assertEquals(listOf("start-once"), rig.input.calls)
        rig.controller.onResults(listOf("point A"))
        assertFalse(rig.controller.singleCommand)
        assertFalse(rig.controller.enabled)
        rig.controller.onResults(listOf("point A"))
        assertEquals(1, rig.board.score.pointsA, "results after the single command are ignored")
    }

    @Test
    fun confirmationUndoAndStopListening() {
        val rig = Rig(speak = false).visible()
        rig.controller.setEnabled(true)
        rig.controller.onResults(listOf("Dillon scores"))
        assertTrue(rig.controller.feedback!!.undoable)
        rig.controller.undoLast()
        assertEquals(0, rig.board.score.pointsA)
        rig.controller.onResults(listOf("stop listening"))
        assertFalse(rig.controller.enabled)
        assertFalse(rig.board.voiceScoringOn)
        assertEquals("Voice scoring off.", rig.controller.feedback?.message)
        assertEquals("stop", rig.input.calls.last())
    }

    @Test
    fun finishingASetOrTheMatchKeepsListening() {
        val rig = Rig(speak = false).visible()
        rig.board.setBestOf(1)
        repeat(20) { rig.board.addPoint(Side.A) }
        rig.controller.setEnabled(true)
        rig.controller.onResults(listOf("point Dillon"))
        assertTrue(rig.board.score.finished)
        assertTrue(rig.controller.enabled, "a finished match doesn't switch voice scoring off")
        assertTrue(rig.input.listening)
        val finished = rig.board.score
        // Point commands are ignored with a message…
        rig.controller.onResults(listOf("point Priya"))
        assertEquals(finished, rig.board.score)
        assertEquals(VoiceScoring.MATCH_OVER, rig.controller.feedback?.message)
        // …but the score can still be read, and undo steps back into the match.
        rig.controller.onResults(listOf("what's the score"))
        assertEquals("Dillon won the match 1–0", rig.controller.feedback?.message)
        rig.speech.finish!!.invoke() // the score is always read aloud; wait out the echo grace period
        rig.now += VoiceScoringController.ECHO_GRACE_MILLIS
        rig.controller.onResults(listOf("undo"))
        assertFalse(rig.board.score.finished)
        assertEquals(20, rig.board.score.pointsA)
        // Listening carries on into the next match.
        rig.board.newMatch()
        rig.controller.onResults(listOf("point Priya"))
        assertEquals(1, rig.board.score.pointsB)
        assertEquals(listOf("start-continuous"), rig.input.calls.filter { it.startsWith("st") })
    }

    @Test
    fun switchingOnOverAFinishedMatchIsAllowed() {
        val rig = Rig(speak = false).visible()
        rig.board.setBestOf(1)
        repeat(21) { rig.board.addPoint(Side.A) }
        rig.controller.setEnabled(true)
        assertTrue(rig.controller.enabled)
        assertEquals(listOf("start-continuous"), rig.input.calls)
    }

    @Test
    fun backgroundStopsTheMicrophoneAndForegroundResumesIt() {
        val rig = Rig(speak = false).visible()
        rig.controller.setEnabled(true)
        rig.controller.onBackground()
        assertFalse(rig.input.listening)
        assertFalse(rig.controller.listening)
        assertTrue(rig.controller.enabled, "the switch stays on")
        rig.controller.onResults(listOf("point A"))
        assertEquals(0, rig.board.score.pointsA, "nothing is applied while in the background")
        rig.controller.onForeground(micAllowed = true)
        assertTrue(rig.input.listening)
        assertEquals(listOf("start-continuous", "stop", "start-continuous"), rig.input.calls)
    }

    @Test
    fun backgroundCutsOffASpokenConfirmation() {
        val rig = Rig().visible()
        rig.controller.setEnabled(true)
        rig.controller.onResults(listOf("point A"))
        assertTrue(rig.controller.speaking)
        rig.controller.onBackground()
        assertFalse(rig.controller.speaking)
        assertNull(rig.speech.finish, "speech stopped")
        assertEquals(listOf("start-continuous", "app-speaking", "app-quiet", "stop"), rig.input.calls)
    }

    @Test
    fun theSwitchSurvivesLeavingAndReturningToTheScreen() {
        val board = Rig.newBoard()
        val first = Rig(speak = false, board = board).visible()
        first.controller.setEnabled(true)
        first.controller.release() // left the screen
        assertEquals(listOf("start-continuous", "destroy"), first.input.calls)
        assertTrue(board.voiceScoringOn)
        val second = Rig(speak = false, board = board)
        assertTrue(second.controller.enabled)
        assertTrue(second.input.calls.isEmpty(), "nothing starts until the screen is visible")
        second.visible()
        assertEquals(listOf("start-continuous"), second.input.calls, "listening resumes on return")
    }

    @Test
    fun resumingWithTheMicrophoneRevokedSwitchesOff() {
        val board = Rig.newBoard().apply { voiceScoringOn = true }
        val rig = Rig(board = board)
        rig.controller.onForeground(micAllowed = false)
        assertFalse(rig.controller.enabled)
        assertTrue(rig.input.calls.isEmpty())
        assertEquals(VoiceRetryPolicy.NO_PERMISSION_MESSAGE, rig.controller.feedback?.message)
    }

    @Test
    fun listenerGivingUpIsShownAndTurnsOff() {
        val rig = Rig().visible()
        rig.controller.setEnabled(true)
        rig.controller.onStopped(VoiceRetryPolicy.NO_OFFLINE_MODEL_MESSAGE)
        assertFalse(rig.controller.enabled)
        assertEquals(VoiceRetryPolicy.NO_OFFLINE_MODEL_MESSAGE, rig.controller.feedback?.message)
        assertTrue(rig.controller.feedback!!.isError)
    }

    @Test
    fun unavailableDeviceNeverStarts() {
        val rig = Rig(unavailable = "Voice scoring is available on Android").visible()
        rig.controller.setEnabled(true)
        rig.controller.listenOnce()
        assertTrue(rig.input.calls.isEmpty())
        assertFalse(rig.controller.enabled)
        assertEquals("Voice scoring is available on Android", rig.controller.feedback?.message)
    }

    @Test
    fun releaseStopsEverythingAndIgnoresLateCallbacks() {
        val rig = Rig().visible()
        rig.controller.setEnabled(true)
        rig.controller.onResults(listOf("point A"))
        val pendingFinish = rig.speech.finish
        rig.controller.release()
        assertEquals("destroy", rig.input.calls.last())
        assertTrue(rig.speech.shutDown)
        pendingFinish?.invoke()
        rig.now += 10_000
        rig.controller.onResults(listOf("point A"))
        assertEquals(1, rig.board.score.pointsA)
        assertEquals("destroy", rig.input.calls.last(), "nothing restarts after release")
        assertNull(rig.controller.feedback?.takeIf { it.message.contains("2") })
    }
}
