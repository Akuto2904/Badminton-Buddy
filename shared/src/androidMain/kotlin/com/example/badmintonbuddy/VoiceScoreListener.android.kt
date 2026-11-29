package com.example.badmintonbuddy

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer

/**
 * Voice scoring on Android with [SpeechRecognizer].
 *
 * - Prefers the on-device recogniser (Android 12+, when available) and asks for offline recognition,
 *   so audio stays on the phone where the device supports it. Falls back to the standard recogniser.
 * - A recogniser stops after each phrase, so continuous listening restarts it after every result and
 *   after silence/no-match; other errors are retried with a backoff and then given up ([VoiceRetryPolicy]).
 * - Audio is only streamed to the recogniser for recognition; nothing is recorded or saved by the app.
 *
 * Every call must come from the main thread; recogniser callbacks also arrive there.
 */
actual class VoiceScoreListener actual constructor(
    private val callbacks: VoiceListenerCallbacks
) : VoiceInput {
    private val main = Handler(Looper.getMainLooper())
    private val policy = VoiceRetryPolicy()
    private var recognizer: SpeechRecognizer? = null
    private var active = false
    private var continuous = false
    private var destroyed = false
    /** Cleared if the on-device recogniser can't handle the language, so the standard one is used instead. */
    private var preferOnDevice = true
    private var usingOnDevice = false

    private val context: Context? get() = AndroidAppContext.applicationContext

    override val unavailableReason: String?
        get() {
            val ctx = context ?: return "Voice scoring isn't ready yet. Try again in a moment."
            return if (onDeviceAvailable(ctx) || SpeechRecognizer.isRecognitionAvailable(ctx)) null
            else VoiceRetryPolicy.NO_RECOGNIZER_MESSAGE
        }

    override fun start(continuous: Boolean) {
        checkMainThread()
        if (destroyed) return
        this.continuous = continuous
        active = true
        policy.reset()
        main.removeCallbacksAndMessages(null)
        startRecognizer()
    }

    override fun stop() {
        checkMainThread()
        val wasActive = active
        active = false
        main.removeCallbacksAndMessages(null)
        recognizer?.cancel()
        if (wasActive) callbacks.onListeningChanged(false)
    }

    override fun destroy() {
        checkMainThread()
        if (destroyed) return
        stop()
        destroyed = true
        releaseRecognizer()
    }

    private fun startRecognizer() {
        if (!active || destroyed) return
        val ctx = context ?: return giveUp(VoiceRetryPolicy.NO_RECOGNIZER_MESSAGE)
        val current = recognizer ?: createRecognizer(ctx)?.also { recognizer = it }
            ?: return giveUp(VoiceRetryPolicy.NO_RECOGNIZER_MESSAGE)
        try {
            current.startListening(recognizerIntent(ctx))
        } catch (e: SecurityException) {
            giveUp(VoiceRetryPolicy.NO_PERMISSION_MESSAGE)
        } catch (e: Exception) {
            handleError(VoiceErrorKind.CLIENT)
        }
    }

    private fun createRecognizer(ctx: Context): SpeechRecognizer? = runCatching {
        val onDevice = preferOnDevice && onDeviceAvailable(ctx)
        usingOnDevice = onDevice
        val created = if (onDevice && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            SpeechRecognizer.createOnDeviceSpeechRecognizer(ctx)
        } else if (SpeechRecognizer.isRecognitionAvailable(ctx)) {
            SpeechRecognizer.createSpeechRecognizer(ctx)
        } else {
            null
        }
        created?.apply { setRecognitionListener(listener) }
    }.getOrNull()

    private fun onDeviceAvailable(ctx: Context): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && SpeechRecognizer.isOnDeviceRecognitionAvailable(ctx)

    private fun recognizerIntent(ctx: Context) = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
        putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5)
        putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
        putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
        putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, ctx.packageName)
    }

    private val listener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {
            if (active) callbacks.onListeningChanged(true)
        }

        override fun onResults(results: Bundle?) {
            if (!active) return
            callbacks.onListeningChanged(false)
            policy.reset()
            val transcripts = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty()
            if (!continuous) active = false
            callbacks.onResults(transcripts)
            // The callback may have stopped us (e.g. to speak a confirmation); only restart if still on.
            if (active && continuous) main.postDelayed(::startRecognizer, VoiceRetryPolicy.QUIET_RESTART_MILLIS)
        }

        override fun onError(error: Int) {
            if (!active) return
            callbacks.onListeningChanged(false)
            handleError(VoiceErrorKind.fromAndroidCode(error))
        }

        override fun onBeginningOfSpeech() = Unit
        override fun onRmsChanged(rmsdB: Float) = Unit
        override fun onBufferReceived(buffer: ByteArray?) = Unit
        override fun onEndOfSpeech() = Unit
        override fun onPartialResults(partialResults: Bundle?) = Unit
        override fun onEvent(eventType: Int, params: Bundle?) = Unit
    }

    private fun handleError(kind: VoiceErrorKind) {
        if (kind == VoiceErrorKind.LANGUAGE_UNAVAILABLE && usingOnDevice) {
            // The on-device model doesn't cover this language: switch to the standard recogniser once.
            preferOnDevice = false
            releaseRecognizer()
            main.post(::startRecognizer)
            return
        }
        when (val decision = policy.onError(kind, continuous)) {
            is VoiceRetryPolicy.Decision.Retry -> {
                // A recogniser that reported a client/busy/server error is often stuck; start a fresh one.
                if (kind != VoiceErrorKind.NO_MATCH && kind != VoiceErrorKind.SPEECH_TIMEOUT) releaseRecognizer()
                main.postDelayed(::startRecognizer, decision.delayMillis)
            }
            is VoiceRetryPolicy.Decision.Stop -> giveUp(decision.message)
        }
    }

    private fun giveUp(message: String) {
        active = false
        main.removeCallbacksAndMessages(null)
        releaseRecognizer()
        callbacks.onListeningChanged(false)
        callbacks.onStopped(message)
    }

    private fun releaseRecognizer() {
        recognizer?.let { runCatching { it.cancel() }; runCatching { it.destroy() } }
        recognizer = null
    }

    private fun checkMainThread() {
        check(Looper.myLooper() == Looper.getMainLooper()) { "VoiceScoreListener must be used on the main thread." }
    }
}
