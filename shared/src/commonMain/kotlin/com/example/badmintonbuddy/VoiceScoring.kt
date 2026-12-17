package com.example.badmintonbuddy

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

// =============================================================================
// Speech input (platform)
// =============================================================================

/** Events from the speech recogniser, always delivered on the main thread. */
interface VoiceListenerCallbacks {
    /** Alternative transcripts for one phrase, best first. */
    fun onResults(transcripts: List<String>)

    /**
     * The listener has stopped for good (a non-recoverable error, or a single command heard nothing);
     * [message] is user-facing. Recoverable errors never get here: the listener recovers silently.
     */
    fun onStopped(message: String)
}

/** Start/stop control over a speech recogniser; see [VoiceScoreListener]. */
interface VoiceInput {
    /** Null when speech recognition can be used; otherwise a user-facing reason it can't. */
    val unavailableReason: String?

    /**
     * Starts listening. With [continuous], it keeps listening (one long session where supported,
     * otherwise quiet restarts) until [stop]; otherwise it stops after one phrase.
     */
    fun start(continuous: Boolean)

    /** Stops listening (and any pending restart). Safe to call when already stopped. */
    fun stop()

    /** True while the app speaks a confirmation: the listener must not mute any sound then. */
    fun setAppSpeaking(speaking: Boolean) = Unit

    /** Releases the recogniser; the listener must not be used afterwards. */
    fun destroy()
}

/**
 * Speech recognition for voice scoring. Android: `android.speech.SpeechRecognizer`, preferring the
 * on-device recogniser. iOS: a stub that reports voice scoring is unavailable. Must be used on the main thread.
 */
expect class VoiceScoreListener(callbacks: VoiceListenerCallbacks) : VoiceInput

/**
 * Runtime microphone permission. [request] shows the system prompt and reports whether access was
 * granted; [openSettings] opens the app's system settings page (null where unsupported).
 */
class MicPermission(
    val isGranted: () -> Boolean,
    val request: (onResult: (Boolean) -> Unit) -> Unit,
    val openSettings: (() -> Unit)?
)

/** Remembers the microphone permission helper for this screen. Nothing is requested until [MicPermission.request]. */
@Composable
expect fun rememberMicPermission(): MicPermission

/** Platform-neutral recogniser errors (Android's `SpeechRecognizer.ERROR_*`). */
enum class VoiceErrorKind {
    NO_MATCH, SPEECH_TIMEOUT, BUSY, CLIENT, AUDIO, SERVER, NETWORK, NO_PERMISSION, LANGUAGE_UNAVAILABLE,
    NO_RECOGNIZER, TOO_MANY_REQUESTS, OTHER;

    companion object {
        /** Maps `android.speech.SpeechRecognizer.ERROR_*` codes. */
        fun fromAndroidCode(code: Int): VoiceErrorKind = when (code) {
            1, 2 -> NETWORK // NETWORK_TIMEOUT, NETWORK
            3 -> AUDIO
            4, 11 -> SERVER // SERVER, SERVER_DISCONNECTED
            5 -> CLIENT
            6 -> SPEECH_TIMEOUT
            7 -> NO_MATCH
            8 -> BUSY
            9 -> NO_PERMISSION
            10 -> TOO_MANY_REQUESTS
            12, 13, 14 -> LANGUAGE_UNAVAILABLE // LANGUAGE_NOT_SUPPORTED, LANGUAGE_UNAVAILABLE, CANNOT_CHECK_SUPPORT
            else -> OTHER
        }
    }
}

/**
 * Decides what to do after a recogniser error.
 *
 * - Silence and unmatched speech are normal between rallies: continuous listening restarts at once.
 * - Busy, client (e.g. after a stop), audio and other transient errors are retried silently with a
 *   growing delay (capped), however often they happen; voice scoring stays on.
 * - Only errors retrying can't fix stop it: microphone permission revoked, no recogniser, or a
 *   recogniser that keeps needing a network (no offline model) [maxNetworkFailures] times in a row.
 */
class VoiceRetryPolicy(private val maxNetworkFailures: Int = 3) {
    sealed interface Decision {
        data class Retry(val delayMillis: Long) : Decision
        data class Stop(val message: String) : Decision
    }

    private var failures = 0
    private var networkFailures = 0

    /** Call when a phrase is recognised: failures no longer count as consecutive. */
    fun reset() {
        failures = 0
        networkFailures = 0
    }

    fun onError(kind: VoiceErrorKind, continuous: Boolean): Decision {
        when (kind) {
            VoiceErrorKind.NO_MATCH, VoiceErrorKind.SPEECH_TIMEOUT ->
                return if (continuous) Decision.Retry(QUIET_RESTART_MILLIS) else Decision.Stop(NOTHING_HEARD)
            VoiceErrorKind.NO_PERMISSION -> return Decision.Stop(NO_PERMISSION_MESSAGE)
            VoiceErrorKind.NO_RECOGNIZER -> return Decision.Stop(NO_RECOGNIZER_MESSAGE)
            else -> Unit
        }
        failures++
        val needsNetwork = kind == VoiceErrorKind.NETWORK || kind == VoiceErrorKind.SERVER ||
            kind == VoiceErrorKind.LANGUAGE_UNAVAILABLE
        if (needsNetwork && ++networkFailures >= maxNetworkFailures) return Decision.Stop(NO_OFFLINE_MODEL_MESSAGE)
        // A single command gives up after a few tries; continuous listening never does for these.
        if (!continuous && failures >= maxNetworkFailures) return Decision.Stop(TRY_AGAIN_MESSAGE)
        val delay = BACKOFF_MILLIS shl (failures - 1).coerceAtMost(4) // 500 ms, 1 s, 2 s, 4 s, then 5 s
        return Decision.Retry(delay.coerceAtMost(MAX_BACKOFF_MILLIS))
    }

    companion object {
        const val QUIET_RESTART_MILLIS = 250L
        const val BACKOFF_MILLIS = 500L
        const val MAX_BACKOFF_MILLIS = 5_000L
        const val NOTHING_HEARD = "Didn't hear a command. Tap the mic and try again."
        const val TRY_AGAIN_MESSAGE = "Speech recognition isn't responding right now. Tap the mic and try again."
        const val NO_PERMISSION_MESSAGE =
            "Microphone access is off. Allow it for Badminton Buddy in Settings to use voice scoring."
        const val NO_RECOGNIZER_MESSAGE = "This device has no speech recognition service, so voice scoring isn't available."
        const val NO_OFFLINE_MODEL_MESSAGE =
            "Speech recognition needs a network connection or an offline speech pack. Connect to the internet, or " +
                "download offline speech recognition for your language in your phone's settings."
    }
}

// =============================================================================
// Applying commands to the scoreboard
// =============================================================================

/** What a voice command did: shown on screen, optionally spoken, and whether "Undo" makes sense. */
data class VoiceOutcome(
    val message: String,
    val speech: String?,
    val undoable: Boolean,
    val stopListening: Boolean = false
)

object VoiceScoring {
    const val MATCH_OVER =
        "The match is over, so no point was changed. Tap Continue match or New match to keep scoring — " +
            "voice scoring is still listening."

    /**
     * Applies [command] through the scoreboard's normal actions (the same calls the buttons make), so
     * deuce, the cap, set and match completion, doubles rotation, undo history and saving are unchanged.
     */
    fun apply(scoreboard: ScorekeepingViewModel, command: VoiceCommand): VoiceOutcome {
        val before = scoreboard.score
        val names = scoreboard.names
        val type = before.config.matchType
        fun label(side: Side) = names.short(side, type)

        return when (command) {
            is VoiceCommand.AddPoint -> {
                if (before.finished) return VoiceOutcome(MATCH_OVER, null, undoable = false)
                scoreboard.addPoint(command.side)
                val after = scoreboard.score
                val who = label(command.side)
                val newSet = after.finishedSets.size > before.finishedSets.size
                if (newSet) {
                    val set = after.finishedSets.last()
                    val winner = set.winner
                    val result = pointsFirst(set.pointsA, set.pointsB, winner)
                    if (after.finished) {
                        val matchWinner = after.winner
                        val summary = if (matchWinner != null) {
                            "${label(matchWinner)} wins the match ${after.sets(matchWinner)}–${after.sets(matchWinner.other)}"
                        } else "Series level at ${after.setsA}–${after.setsB}"
                        VoiceOutcome(
                            "Point to $who — ${label(winner)} wins the set $result. $summary.",
                            "Point to $who. ${label(winner)} wins the set, ${spoken(result)}. $summary.",
                            undoable = true
                        )
                    } else {
                        VoiceOutcome(
                            "Point to $who — ${label(winner)} wins set ${after.finishedSets.size}, $result",
                            "Point to $who. ${label(winner)} wins set ${after.finishedSets.size}, ${spoken(result)}.",
                            undoable = true
                        )
                    }
                } else {
                    VoiceOutcome(
                        "Point to $who — ${pointsFirst(after.pointsA, after.pointsB, command.side)}",
                        "Point to $who. ${spokenScore(after, names)}",
                        undoable = true
                    )
                }
            }
            is VoiceCommand.RemovePoint -> {
                if (before.finished) return VoiceOutcome(MATCH_OVER, null, undoable = false)
                val who = label(command.side)
                if (before.points(command.side) == 0) {
                    return VoiceOutcome("$who has no points to remove in this set.", null, undoable = false)
                }
                scoreboard.removePoint(command.side)
                val after = scoreboard.score
                VoiceOutcome(
                    "Point removed from $who — ${pointsFirst(after.pointsA, after.pointsB, command.side)}",
                    "Point removed from $who. ${spokenScore(after, names)}",
                    undoable = true
                )
            }
            VoiceCommand.Undo -> {
                if (!scoreboard.canUndo) return VoiceOutcome("Nothing to undo.", null, undoable = false)
                scoreboard.undo()
                VoiceOutcome("Undone — ${writtenScore(scoreboard.score, names)}", "Undone. ${spokenScore(scoreboard.score, names)}", undoable = false)
            }
            VoiceCommand.SwitchServer -> {
                if (before.finished) return VoiceOutcome("The match is over, so the server wasn't changed.", null, undoable = false)
                scoreboard.switchServer()
                val server = label(scoreboard.score.server)
                VoiceOutcome("Server switched — $server to serve", "$server to serve.", undoable = true)
            }
            VoiceCommand.ReadScore ->
                VoiceOutcome(writtenScore(before, names), spokenScore(before, names), undoable = false)
            VoiceCommand.StopListening ->
                VoiceOutcome("Voice scoring off.", null, undoable = false, stopListening = true)
        }
    }

    /** "12–10" with [side]'s points first, the way a player calls their own score. */
    private fun pointsFirst(pointsA: Int, pointsB: Int, side: Side): String =
        if (side == Side.A) "$pointsA–$pointsB" else "$pointsB–$pointsA"

    private fun spoken(result: String): String {
        val (x, y) = result.split('–')
        return if (x == y) "$x all" else "$x $y"
    }

    /** "Dillon 12 – Priya 10 • Set 2 • Sets 1–0" (or the match result once finished). */
    fun writtenScore(score: MatchScore, names: PlayerNames): String {
        val type = score.config.matchType
        val a = names.short(Side.A, type)
        val b = names.short(Side.B, type)
        if (score.finished) {
            val winner = score.winner ?: return "Series level at ${score.setsA}–${score.setsB} sets"
            return "${names.short(winner, type)} won the match ${score.sets(winner)}–${score.sets(winner.other)}"
        }
        return "$a ${score.pointsA} – ${score.pointsB} $b • Set ${score.currentSetNumber} • Sets ${score.setsA}–${score.setsB}"
    }

    /** "Dillon 12, Priya 10. Dillon to serve." — tied scores the badminton way ("10 all"). */
    fun spokenScore(score: MatchScore, names: PlayerNames): String {
        val type = score.config.matchType
        if (score.finished) return writtenScore(score, names).replace("–", " ") + "."
        val a = names.short(Side.A, type)
        val b = names.short(Side.B, type)
        val points = if (score.pointsA == score.pointsB) "${score.pointsA} all" else "$a ${score.pointsA}, $b ${score.pointsB}"
        val sets = if (score.finishedSets.isEmpty()) "" else " Sets ${score.setsA} ${score.setsB}."
        return "$points.$sets ${names.short(score.server, type)} to serve."
    }

    /** Example phrases for the help sheet, using the current names. */
    fun helpPhrases(names: PlayerNames, type: MatchType): List<Pair<String, List<String>>> {
        val a = sideWord(names, type, Side.A)
        val b = sideWord(names, type, Side.B)
        return listOf(
            "Add a point" to listOf("“Point to $a”", "“$a scores”", "“$b wins the rally”", "“Point B”"),
            "Remove a point" to listOf("“Remove point from $b”", "“Take a point off $a”", "“Minus one B”"),
            "Other" to listOf("“Undo”", "“Switch server”", "“What's the score?”", "“Stop listening”")
        )
    }

    private fun sideWord(names: PlayerNames, type: MatchType, side: Side): String {
        val first = if (side == Side.A) 0 else 2
        val custom = names.entries[first].trim()
        return when {
            custom.isNotEmpty() -> custom
            type == MatchType.SINGLES -> names.player(side, 0, type)
            else -> "Team ${side.name}"
        }
    }
}

// =============================================================================
// Controller: listening, commands, confirmations
// =============================================================================

/** The confirmation under the mic button; [id] changes every time so repeats are still shown. */
data class VoiceFeedback(val id: Int, val message: String, val undoable: Boolean, val isError: Boolean = false)

/**
 * Runs voice scoring for one visit to the Scorekeeping screen: parses what the recogniser hears,
 * applies commands to [scoreboard] and confirms them.
 *
 * - The Voice scoring switch ([enabled]) is stored in [ScorekeepingViewModel.voiceScoringOn], so it
 *   survives rotation and leaving and returning to the screen. While it's on and the screen is in the
 *   foreground, listening never stops on its own: not after silence, nor when a set or match ends.
 * - [onBackground] stops the microphone (the app never listens in the background); [onForeground]
 *   resumes it if the switch is still on.
 * - Spoken confirmations don't close the microphone. Instead, results that arrive while the app is
 *   speaking, and for [ECHO_GRACE_MILLIS] after it finishes, are dropped, so the app never scores
 *   from its own voice.
 */
class VoiceScoringController(
    private val scoreboard: ScorekeepingViewModel,
    listenerFactory: (VoiceListenerCallbacks) -> VoiceInput,
    private val speech: SpeechEngine,
    private val speakConfirmations: () -> Boolean,
    private val clock: () -> Long = ::currentTimeMillis
) : VoiceListenerCallbacks {
    /** The Voice scoring switch. */
    val enabled: Boolean get() = scoreboard.voiceScoringOn

    /** Listening for a single command from the mic button (only while the switch is off). */
    var singleCommand by mutableStateOf(false)
        private set

    /** The screen is visible, so the microphone may be used. */
    var foreground by mutableStateOf(false)
        private set

    /** The microphone is in use: steady while voice scoring is on, through any quiet restarts. */
    val listening: Boolean get() = !released && foreground && (enabled || singleCommand)

    /** A confirmation is being spoken (the microphone stays open; what it hears is ignored). */
    var speaking by mutableStateOf(false)
        private set

    var feedback by mutableStateOf<VoiceFeedback?>(null)
        private set

    private val listener: VoiceInput = listenerFactory(this)
    private var nextFeedbackId = 0
    private var released = false
    private var speechGeneration = 0
    private var ignoreResultsUntil = 0L

    val unavailableReason: String? get() = listener.unavailableReason

    /** Turns the Voice scoring switch on or off. Turning on starts listening if the screen is visible. */
    fun setEnabled(on: Boolean) {
        if (released) return
        if (on) {
            unavailableReason?.let { return show(it, undoable = false, isError = true) }
            singleCommand = false
            scoreboard.voiceScoringOn = true
            if (foreground) listener.start(continuous = true)
        } else {
            val wasOn = enabled
            scoreboard.voiceScoringOn = false
            singleCommand = false
            stopSpeaking()
            listener.stop()
            if (wasOn) show("Voice scoring off.", undoable = false)
        }
    }

    /** Listen for one command, then stop (the mic button while the switch is off). */
    fun listenOnce() {
        if (released || enabled || !foreground) return
        unavailableReason?.let { return show(it, undoable = false, isError = true) }
        singleCommand = true
        stopSpeaking()
        listener.start(continuous = false)
    }

    /** Stops a single-command listen without changing the switch. */
    fun cancelSingleCommand() {
        if (!singleCommand) return
        singleCommand = false
        listener.stop()
    }

    /**
     * The screen became visible. Resumes listening if the switch is on and [micAllowed]; if the
     * microphone permission was revoked meanwhile, the switch goes off with an explanation.
     */
    fun onForeground(micAllowed: Boolean) {
        if (released) return
        foreground = true
        if (!enabled) return
        if (!micAllowed) {
            scoreboard.voiceScoringOn = false
            show(VoiceRetryPolicy.NO_PERMISSION_MESSAGE, undoable = false, isError = true)
            return
        }
        listener.start(continuous = true)
    }

    /** The app went to the background or the screen turned off: stop the microphone, keep the switch. */
    fun onBackground() {
        if (released) return
        foreground = false
        singleCommand = false
        stopSpeaking()
        listener.stop()
    }

    /** True while results must be ignored because they may be the app hearing its own confirmation. */
    private fun ignoringOwnVoice(): Boolean = speaking || clock() < ignoreResultsUntil

    override fun onResults(transcripts: List<String>) {
        if (released || !listening) return
        if (ignoringOwnVoice()) return
        val heard = transcripts.firstOrNull { it.isNotBlank() }?.trim()
        if (heard == null && enabled) return // an empty segment: nothing was said
        singleCommand = false
        val command = parseScoreCommand(transcripts, scoreboard.names, scoreboard.score.config.matchType)
        if (command == null) {
            show(if (heard == null) "Didn't catch that." else "Didn't catch that: “$heard”", undoable = false, isError = true)
            return
        }
        val outcome = VoiceScoring.apply(scoreboard, command)
        if (outcome.stopListening) {
            setEnabled(false)
            return
        }
        show(outcome.message, outcome.undoable)
        val wantsSpeech = command == VoiceCommand.ReadScore || speakConfirmations()
        // A command that reached the interval or ended a game: say "Interval" / "Change ends" in the
        // same utterance, so it's covered by the same ignore window as the confirmation.
        val prompt = scoreboard.prompt?.takeIf { wantsSpeech && it.announcement != null && scoreboard.claimPromptSpeech(it) }
        val text = listOfNotNull(outcome.speech, prompt?.announcement).joinToString(" ")
        text.takeIf { wantsSpeech && it.isNotEmpty() }?.let(::speak)
    }

    /**
     * Speaks an interval / change-of-ends / break prompt raised by a tap, when voice scoring is on and
     * spoken confirmations are on. It goes through the same path as confirmations, so the recogniser
     * ignores it (and its echo) and it can never be heard as a command. Each prompt is spoken once.
     */
    fun announce(prompt: MatchPrompt) {
        if (released || !enabled || !speakConfirmations()) return
        val text = prompt.announcement ?: return
        if (!scoreboard.claimPromptSpeech(prompt)) return
        speak(text)
    }

    override fun onStopped(message: String) {
        if (released) return
        if (message != VoiceRetryPolicy.NOTHING_HEARD) scoreboard.voiceScoringOn = false
        singleCommand = false
        show(message, undoable = false, isError = message != VoiceRetryPolicy.NOTHING_HEARD)
    }

    /** The confirmation's Undo action. */
    fun undoLast() {
        if (!scoreboard.canUndo) return
        scoreboard.undo()
        show("Undone — ${VoiceScoring.writtenScore(scoreboard.score, scoreboard.names)}", undoable = false)
    }

    fun dismissFeedback() {
        feedback = null
    }

    /**
     * The screen is gone: stops everything and frees the recogniser and speech engine. The switch
     * keeps its value, so listening resumes when the user comes back. Safe to call more than once.
     */
    fun release() {
        if (released) return
        singleCommand = false
        speaking = false
        speechGeneration++
        released = true
        listener.destroy()
        speech.stop()
        speech.shutdown()
    }

    private fun speak(text: String) {
        if (released || !speech.isSupported) return
        val chunks = ReadAloudText.chunks(ReadAloudText.clean(text))
        if (chunks.isEmpty()) return
        speaking = true
        listener.setAppSpeaking(true)
        val generation = ++speechGeneration
        speech.speak(chunks) {
            if (generation != speechGeneration || released) return@speak
            finishSpeaking()
        }
    }

    private fun stopSpeaking() {
        if (!speaking) return
        speechGeneration++
        speech.stop()
        finishSpeaking()
    }

    private fun finishSpeaking() {
        speaking = false
        ignoreResultsUntil = clock() + ECHO_GRACE_MILLIS
        listener.setAppSpeaking(false)
    }

    private fun show(message: String, undoable: Boolean, isError: Boolean = false) {
        feedback = VoiceFeedback(nextFeedbackId++, message, undoable, isError)
    }

    companion object {
        /**
         * How long after a spoken confirmation ends its echo may still arrive as a result. A recogniser
         * only finalises a phrase once it has heard silence after it: on a Pixel 7 the confirmation's
         * echo arrived 1.1–1.2 s after speech ended, so 500 ms wasn't enough.
         */
        const val ECHO_GRACE_MILLIS = 1_500L
    }
}
