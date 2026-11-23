package com.example.badmintonbuddy

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect

/** Platform speech output used by [ReadAloudController]. */
interface SpeechEngine {
    /** False when this platform/device can't speak; the Read Aloud button is then hidden. */
    val isSupported: Boolean

    /**
     * Speaks [chunks] in order, replacing anything already playing. [onFinished] runs once on the
     * main thread when the last chunk finishes, fails, or speech can't start.
     */
    fun speak(chunks: List<String>, onFinished: () -> Unit)

    /** Stops speaking immediately. Pending [speak] callbacks may be dropped. */
    fun stop()

    /** Releases the engine; it must not be used afterwards. */
    fun shutdown()
}

/**
 * Built-in text-to-speech. Android uses `android.speech.tts.TextToSpeech`; iOS is currently a
 * no-op ([SpeechEngine.isSupported] = false).
 */
expect class TextToSpeechSpeaker() : SpeechEngine

/**
 * Tracks which piece of text is being read aloud and guarantees safe cleanup: stale "finished"
 * callbacks from an earlier utterance never clear a newer one, and nothing speaks after [release].
 */
class ReadAloudController(private val engine: SpeechEngine) {
    /** Key of the text currently being read, or null when silent. */
    var speakingKey by mutableStateOf<String?>(null)
        private set

    private var generation = 0
    private var released = false

    val isSupported: Boolean get() = !released && engine.isSupported

    fun isSpeaking(key: String): Boolean = speakingKey == key

    /** Starts reading [text] under [key], or stops if that key is already being read. */
    fun toggle(key: String, text: String) {
        if (isSpeaking(key)) stop() else speak(key, text)
    }

    fun speak(key: String, text: String) {
        if (!isSupported) return
        val chunks = ReadAloudText.chunks(ReadAloudText.clean(text))
        if (chunks.isEmpty()) return
        val current = ++generation
        speakingKey = key
        engine.speak(chunks) {
            if (current == generation) speakingKey = null
        }
    }

    fun stop() {
        generation++
        if (speakingKey != null) {
            speakingKey = null
            if (!released) engine.stop()
        }
    }

    /** Stops speech and shuts the engine down. Safe to call more than once. */
    fun release() {
        if (released) return
        generation++
        speakingKey = null
        released = true
        engine.stop()
        engine.shutdown()
    }
}

/** Pure text preparation for speech: readable punctuation and engine-sized chunks. */
object ReadAloudText {
    /** Conservative per-utterance limit (Android's engine maximum is about 4,000 characters). */
    const val MAX_CHUNK_LENGTH = 3_000

    private val NUMBER_RANGE = Regex("(\\d+)\\s*[–-]\\s*(\\d+)")
    private val HORIZONTAL_WHITESPACE = Regex("[ \\t]+")
    private val SENTENCE_BREAK = Regex("(?<=[.!?])\\s+")

    /**
     * Turns UI shorthand into speakable text: "0.70 mm • 20–24 lb" → "0.70 mm, 20 to 24 lb", and
     * tied scores read the badminton way ("20–20" → "20 all").
     */
    fun clean(text: String): String = NUMBER_RANGE
        .replace(text) { match ->
            val (from, to) = match.destructured
            if (from == to) "$from all" else "$from to $to"
        }
        .replace(" • ", ", ")
        .replace("•", "")
        .replace(" / ", " or ")
        .replace("–", ", ")
        .replace(HORIZONTAL_WHITESPACE, " ")
        .lines()
        .map { it.trim() }
        .filter { it.isNotEmpty() }
        .joinToString("\n")

    /** Splits [text] into chunks no longer than [max], preferring line then sentence boundaries. */
    fun chunks(text: String, max: Int = MAX_CHUNK_LENGTH): List<String> {
        require(max > 0)
        val pieces = text.lines().flatMap { line ->
            if (line.length <= max) listOf(line)
            else line.split(SENTENCE_BREAK).flatMap { sentence -> sentence.chunked(max) }
        }.map { it.trim() }.filter { it.isNotEmpty() }

        val result = mutableListOf<String>()
        val current = StringBuilder()
        for (piece in pieces) {
            if (current.isNotEmpty() && current.length + 1 + piece.length > max) {
                result += current.toString()
                current.clear()
            }
            if (current.isNotEmpty()) current.append('\n')
            current.append(piece)
        }
        if (current.isNotEmpty()) result += current.toString()
        return result
    }
}

/**
 * A controller for one screen. Speech stops when the screen leaves composition (navigation, Back)
 * and when the app goes to the background.
 */
@Composable
fun rememberReadAloudController(): ReadAloudController {
    val controller = remember { ReadAloudController(TextToSpeechSpeaker()) }
    DisposableEffect(controller) { onDispose { controller.release() } }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { controller.stop() }
    return controller
}

/**
 * "Read Aloud" / "Stop Reading" toggle. [subject] names what is read for TalkBack, e.g.
 * "the serving rules". Hidden when the device can't speak.
 */
@Composable
fun ReadAloudButton(
    controller: ReadAloudController,
    key: String,
    subject: String,
    modifier: Modifier = Modifier,
    text: () -> String
) {
    if (!controller.isSupported) return
    val speaking = controller.isSpeaking(key)
    OutlinedButton(
        onClick = { controller.toggle(key, text()) },
        modifier = modifier.semantics {
            contentDescription = if (speaking) "Stop reading $subject aloud" else "Read $subject aloud"
        },
        contentPadding = ButtonDefaults.ButtonWithIconContentPadding
    ) {
        Icon(
            if (speaking) Icons.Default.Stop else Icons.AutoMirrored.Filled.VolumeUp,
            contentDescription = null,
            modifier = Modifier.size(ButtonDefaults.IconSize)
        )
        Spacer(Modifier.width(ButtonDefaults.IconSpacing))
        Text(if (speaking) "Stop Reading" else "Read Aloud")
    }
}
