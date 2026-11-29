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

    /** True while the microphone is open and the recogniser is waiting for or hearing speech. */
    fun onListeningChanged(listening: Boolean)

    /** The listener has stopped for good (gave up, or a single command heard nothing); [message] is user-facing. */
    fun onStopped(message: String)
}

/** Start/stop control over a speech recogniser; see [VoiceScoreListener]. */
interface VoiceInput {
    /** Null when speech recognition can be used; otherwise a user-facing reason it can't. */
    val unavailableReason: String?

    /**
     * Starts listening. With [continuous], it restarts after every phrase and after recoverable errors
     * until [stop]; otherwise it stops after one phrase.
     */
    fun start(continuous: Boolean)

    /** Stops listening (and any pending restart). Safe to call when already stopped. */
    fun stop()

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
 * Decides what to do after a recogniser error. Silence and unmatched speech are normal between
 * rallies, so continuous listening just restarts. Other errors are retried with a growing delay, and
 * listening stops with a clear message once they repeat (or at once when retrying can't help).
 */
class VoiceRetryPolicy(private val maxConsecutiveFailures: Int = 3) {
    sealed interface Decision {
        data class Retry(val delayMillis: Long) : Decision
        data class Stop(val message: String) : Decision
    }

    private var failures = 0

    /** Call when a phrase is recognised (or listening restarts by choice): failures no longer count as consecutive. */
    fun reset() {
        failures = 0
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
        if (failures >= maxConsecutiveFailures) {
            return Decision.Stop(
                when (kind) {
                    VoiceErrorKind.NETWORK, VoiceErrorKind.SERVER, VoiceErrorKind.LANGUAGE_UNAVAILABLE -> NO_OFFLINE_MODEL_MESSAGE
                    VoiceErrorKind.AUDIO -> "The microphone isn't working right now, so voice scoring stopped."
                    else -> "Speech recognition keeps failing on this device, so voice scoring stopped. Try again in a moment."
                }
            )
        }
        return Decision.Retry(BACKOFF_MILLIS shl (failures - 1)) // 500 ms, 1 s, 2 s …
    }

    companion object {
        const val QUIET_RESTART_MILLIS = 250L
        const val BACKOFF_MILLIS = 500L
        const val NOTHING_HEARD = "Didn't hear a command. Tap the mic and try again."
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
    const val MATCH_OVER = "The match is over, so no point was changed. Tap Continue match to play another set."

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
 * Runs voice scoring for one Scorekeeping screen: starts/stops the recogniser, parses what it hears,
 * applies commands to [scoreboard] and confirms them. While a confirmation is being spoken the
 * recogniser is paused, so the app never hears (and scores) its own voice; it resumes afterwards.
 */
class VoiceScoringController(
    private val scoreboard: ScorekeepingViewModel,
    listenerFactory: (VoiceListenerCallbacks) -> VoiceInput,
    private val speech: SpeechEngine,
    private val speakConfirmations: () -> Boolean
) : VoiceListenerCallbacks {
    enum class Mode { OFF, CONTINUOUS, SINGLE }

    var mode by mutableStateOf(Mode.OFF)
        private set

    /** The microphone is open right now. */
    var listening by mutableStateOf(false)
        private set

    /** A confirmation is being spoken (listening is paused). */
    var speaking by mutableStateOf(false)
        private set

    var feedback by mutableStateOf<VoiceFeedback?>(null)
        private set

    private val listener: VoiceInput = listenerFactory(this)
    private var nextFeedbackId = 0
    private var released = false
    private var speechGeneration = 0

    val unavailableReason: String? get() = listener.unavailableReason

    /** Voice scoring on: listen for commands until turned off. */
    fun startContinuous() {
        if (!canStart()) return
        mode = Mode.CONTINUOUS
        if (!speaking) listener.start(continuous = true)
    }

    /** Listen for one command, then stop. */
    fun listenOnce() {
        if (!canStart()) return
        mode = Mode.SINGLE
        stopSpeaking()
        listener.start(continuous = false)
    }

    /** Stops listening; [message] (if any) replaces the current confirmation. */
    fun turnOff(message: String? = null) {
        mode = Mode.OFF
        listening = false
        stopSpeaking()
        if (!released) listener.stop()
        message?.let { show(it, undoable = false) }
    }

    private fun canStart(): Boolean {
        if (released) return false
        unavailableReason?.let {
            show(it, undoable = false, isError = true)
            return false
        }
        if (scoreboard.score.finished) {
            show("The match is over. Tap Continue match or New match to score again.", undoable = false, isError = true)
            return false
        }
        return true
    }

    override fun onResults(transcripts: List<String>) {
        if (released || mode == Mode.OFF) return
        if (mode == Mode.SINGLE) mode = Mode.OFF
        val heard = transcripts.firstOrNull { it.isNotBlank() }?.trim()
        val command = parseScoreCommand(transcripts, scoreboard.names, scoreboard.score.config.matchType)
        if (command == null) {
            show(if (heard == null) "Didn't catch that." else "Didn't catch that: “$heard”", undoable = false, isError = true)
            return
        }
        val outcome = VoiceScoring.apply(scoreboard, command)
        val matchEnded = scoreboard.score.finished && mode == Mode.CONTINUOUS
        val message = if (matchEnded) "${outcome.message} Voice scoring is off." else outcome.message
        show(message, outcome.undoable)
        if (outcome.stopListening || matchEnded) turnOffKeepingFeedback()
        val wantsSpeech = command == VoiceCommand.ReadScore || speakConfirmations()
        outcome.speech?.takeIf { wantsSpeech }?.let(::speak)
    }

    override fun onListeningChanged(listening: Boolean) {
        this.listening = listening && !released
    }

    override fun onStopped(message: String) {
        if (released) return
        mode = Mode.OFF
        listening = false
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

    /** Stops everything and frees the recogniser and speech engine. Safe to call more than once. */
    fun release() {
        if (released) return
        mode = Mode.OFF
        listening = false
        speaking = false
        speechGeneration++
        released = true
        listener.destroy()
        speech.stop()
        speech.shutdown()
    }

    private fun turnOffKeepingFeedback() {
        mode = Mode.OFF
        listening = false
        listener.stop()
    }

    private fun speak(text: String) {
        if (released || !speech.isSupported) return
        val chunks = ReadAloudText.chunks(ReadAloudText.clean(text))
        if (chunks.isEmpty()) return
        // Close the microphone first so the confirmation can't be heard as a command.
        listener.stop()
        listening = false
        speaking = true
        val generation = ++speechGeneration
        speech.speak(chunks) {
            if (generation != speechGeneration || released) return@speak
            speaking = false
            if (mode == Mode.CONTINUOUS) listener.start(continuous = true)
        }
    }

    private fun stopSpeaking() {
        if (!speaking) return
        speechGeneration++
        speaking = false
        speech.stop()
    }

    private fun show(message: String, undoable: Boolean, isError: Boolean = false) {
        feedback = VoiceFeedback(nextFeedbackId++, message, undoable, isError)
    }
}
