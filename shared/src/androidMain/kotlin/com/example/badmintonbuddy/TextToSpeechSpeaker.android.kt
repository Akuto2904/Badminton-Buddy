package com.example.badmintonbuddy

import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale
import java.util.UUID

/**
 * Android read-aloud using the system [TextToSpeech] engine.
 *
 * The engine initialises asynchronously; a request made before it is ready is queued and played
 * once ready (or finished immediately if initialisation fails). Engine callbacks arrive on a
 * binder thread and are posted to the main thread before reaching the caller.
 */
actual class TextToSpeechSpeaker actual constructor() : SpeechEngine {
    private val main = Handler(Looper.getMainLooper())

    private enum class State { INITIALISING, READY, FAILED, SHUT_DOWN }

    private var state = State.INITIALISING
    private var pending: Pair<List<String>, () -> Unit>? = null
    /** Callback for the utterance id of the last chunk currently queued. */
    private var finalUtteranceId: String? = null
    private var onFinished: (() -> Unit)? = null

    private val tts: TextToSpeech? = AndroidAppContext.applicationContext?.let { context ->
        TextToSpeech(context) { status -> main.post { onInit(status) } }
    }

    init {
        if (tts == null) state = State.FAILED
    }

    override val isSupported: Boolean
        get() = state == State.INITIALISING || state == State.READY

    private fun onInit(status: Int) {
        val engine = tts
        if (state == State.SHUT_DOWN || engine == null) return
        if (status != TextToSpeech.SUCCESS) {
            state = State.FAILED
            pending?.second?.invoke()
            pending = null
            return
        }
        val language = engine.setLanguage(Locale.getDefault())
        if (language == TextToSpeech.LANG_MISSING_DATA || language == TextToSpeech.LANG_NOT_SUPPORTED) {
            engine.setLanguage(Locale.UK)
        }
        engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) = Unit
            override fun onDone(utteranceId: String?) = finish(utteranceId)
            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) = finish(utteranceId)
            override fun onError(utteranceId: String?, errorCode: Int) = finish(utteranceId)
            override fun onStop(utteranceId: String?, interrupted: Boolean) = finish(utteranceId)
        })
        state = State.READY
        pending?.let { (chunks, callback) ->
            pending = null
            speak(chunks, callback)
        }
    }

    /** Runs the caller's callback once the final chunk of the current request ends. */
    private fun finish(utteranceId: String?) {
        main.post {
            if (utteranceId != null && utteranceId == finalUtteranceId) {
                finalUtteranceId = null
                onFinished?.also { onFinished = null }?.invoke()
            }
        }
    }

    override fun speak(chunks: List<String>, onFinished: () -> Unit) {
        when (state) {
            State.INITIALISING -> {
                pending?.second?.invoke()
                pending = chunks to onFinished
            }
            State.READY -> {
                val engine = tts ?: return onFinished()
                // Replace whatever was playing; its callback is dropped (the controller already moved on).
                this.onFinished = null
                finalUtteranceId = null
                if (chunks.isEmpty()) return onFinished()
                val ids = chunks.map { UUID.randomUUID().toString() }
                finalUtteranceId = ids.last()
                this.onFinished = onFinished
                chunks.forEachIndexed { index, chunk ->
                    val mode = if (index == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
                    if (engine.speak(chunk, mode, null, ids[index]) == TextToSpeech.ERROR) {
                        finalUtteranceId = null
                        this.onFinished = null
                        engine.stop()
                        onFinished()
                        return
                    }
                }
            }
            State.FAILED, State.SHUT_DOWN -> onFinished()
        }
    }

    override fun stop() {
        pending = null
        finalUtteranceId = null
        onFinished = null
        if (state == State.READY) tts?.stop()
    }

    override fun shutdown() {
        if (state == State.SHUT_DOWN) return
        stop()
        state = State.SHUT_DOWN
        tts?.shutdown()
    }
}
