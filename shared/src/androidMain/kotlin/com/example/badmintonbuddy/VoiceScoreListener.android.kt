package com.example.badmintonbuddy

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log
import java.io.IOException
import kotlin.concurrent.thread

/**
 * Voice scoring on Android with [SpeechRecognizer].
 *
 * Continuous listening uses one of two paths:
 * - **Segmented session** (Android 13+, when the recogniser supports it): one session with
 *   `EXTRA_SEGMENTED_SESSION = EXTRA_AUDIO_SOURCE`, fed by the app's own microphone stream
 *   ([MicStream]). Each phrase arrives through `onSegmentResults`, and the session lasts until the
 *   app closes the stream, so it stays open through any silence and the recogniser plays no
 *   start/stop sounds. (Checked on a Pixel 7: the other segmented types still time out after
 *   12–36 s of silence, with a sound each time.) If the recogniser ends the session anyway it is
 *   reopened; if it ignores or rejects segmented mode, the listener switches to the fallback.
 * - **Quiet restarts** (Android 12 and below, or no segmented support): one session per phrase,
 *   restarted after each result and after silence. It asks for long silence timeouts and mutes the
 *   stream the recogniser's beep plays on for a moment around each restart ([BeepMuter]).
 *
 * Recoverable errors restart silently ([VoiceRetryPolicy]); only non-recoverable ones reach
 * [VoiceListenerCallbacks.onStopped]. Prefers the on-device recogniser and offline recognition.
 * Audio is only streamed to the recogniser; nothing is recorded or saved by the app.
 *
 * Every call must come from the main thread; recogniser callbacks also arrive there.
 */
actual class VoiceScoreListener actual constructor(
    private val callbacks: VoiceListenerCallbacks
) : VoiceInput {
    private val restarts = Handler(Looper.getMainLooper())
    private val policy = VoiceRetryPolicy()
    private var recognizer: SpeechRecognizer? = null
    private var active = false
    private var continuous = false
    private var destroyed = false
    /** Cleared if the on-device recogniser can't handle the language, so the standard one is used instead. */
    private var preferOnDevice = true
    private var usingOnDevice = false

    /** Cleared once this device's recogniser turns out to ignore or reject segmented sessions. */
    private var segmentedSupported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
    private var sessionSegmented = false
    private var sessionReady = false
    private var segmentsThisSession = 0
    private var segmentedStartFailures = 0
    private var loggedPath: String? = null
    /** The app's microphone stream feeding the current segmented session. */
    private var micStream: MicStream? = null

    private val context: Context? get() = AndroidAppContext.applicationContext
    private val muter: BeepMuter? by lazy { context?.let(::BeepMuter) }

    override val unavailableReason: String?
        get() {
            val ctx = context ?: return "Voice scoring isn't ready yet. Try again in a moment."
            return if (onDeviceAvailable(ctx) || SpeechRecognizer.isRecognitionAvailable(ctx)) null
            else VoiceRetryPolicy.NO_RECOGNIZER_MESSAGE
        }

    override fun start(continuous: Boolean) {
        checkMainThread()
        if (destroyed) return
        if (active && continuous && this.continuous) return // already listening: don't restart (and beep)
        this.continuous = continuous
        active = true
        policy.reset()
        restarts.removeCallbacksAndMessages(null)
        startSession()
    }

    override fun stop() {
        checkMainThread()
        val wasActive = active
        active = false
        restarts.removeCallbacksAndMessages(null)
        closeMicStream()
        val current = recognizer ?: return
        if (wasActive && continuous && !sessionSegmented) muter?.muteFor(STOP_MUTE_MILLIS)
        runCatching { current.cancel() }
    }

    override fun setAppSpeaking(speaking: Boolean) {
        checkMainThread()
        muter?.appSpeaking = speaking
    }

    override fun destroy() {
        checkMainThread()
        if (destroyed) return
        stop()
        destroyed = true
        releaseRecognizer()
        muter?.unmuteNow()
    }

    private fun startSession() {
        if (!active || destroyed) return
        val ctx = context ?: return giveUp(VoiceRetryPolicy.NO_RECOGNIZER_MESSAGE)
        val current = recognizer ?: createRecognizer(ctx)?.also { recognizer = it }
            ?: return giveUp(VoiceRetryPolicy.NO_RECOGNIZER_MESSAGE)
        sessionSegmented = continuous && segmentedSupported
        sessionReady = false
        segmentsThisSession = 0
        closeMicStream()
        if (sessionSegmented) {
            // The app records the microphone and streams it to the recogniser, so the session lasts
            // until we close the stream rather than until the recogniser's own silence timeout.
            micStream = MicStream.open() ?: return handleError(VoiceErrorKind.AUDIO)
        }
        logPath()
        // Only the quiet-restart fallback is muted. A segmented session over the app's audio plays no
        // recogniser sounds, and a single command keeps the system's usual sounds.
        if (continuous && !sessionSegmented) muter?.muteFor(START_MUTE_MAX_MILLIS)
        var started = false
        try {
            current.startListening(recognizerIntent(ctx, micStream?.recogniserEnd))
            started = true
        } catch (e: SecurityException) {
            giveUp(VoiceRetryPolicy.NO_PERMISSION_MESSAGE)
        } catch (e: Exception) {
            handleError(VoiceErrorKind.CLIENT)
        } finally {
            if (!started) {
                muter?.unmuteNow()
                closeMicStream()
            }
        }
    }

    private fun closeMicStream() {
        micStream?.close()
        micStream = null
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

    private fun recognizerIntent(ctx: Context, audioSource: ParcelFileDescriptor?) = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
        putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5)
        putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
        putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
        putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, ctx.packageName)
        if (audioSource != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            // One segmented session over the app's audio stream: each phrase arrives as a segment, and
            // the session ends only when the stream is closed.
            putExtra(RecognizerIntent.EXTRA_SEGMENTED_SESSION, RecognizerIntent.EXTRA_AUDIO_SOURCE)
            putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE, audioSource)
            putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_CHANNEL_COUNT, 1)
            putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_ENCODING, AudioFormat.ENCODING_PCM_16BIT)
            putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_SAMPLING_RATE, MicStream.SAMPLE_RATE)
        } else if (continuous) {
            // Fewer restarts in quiet spells, where the recogniser honours these (many don't).
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, FALLBACK_MINIMUM_LENGTH_MILLIS)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, FALLBACK_SILENCE_MILLIS)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, FALLBACK_SILENCE_MILLIS)
        }
    }

    private val listener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {
            if (!active) return
            sessionReady = true
            if (sessionSegmented) segmentedStartFailures = 0
            // The start sound has played (or is playing): unmute shortly.
            muter?.shortenMute(UNMUTE_AFTER_READY_MILLIS)
        }

        override fun onEndOfSpeech() {
            // Fallback: the session is about to end with its stop sound, then restart.
            if (active && continuous && !sessionSegmented) muter?.muteFor(START_MUTE_MAX_MILLIS)
        }

        override fun onSegmentResults(segmentResults: Bundle) {
            if (!active) return
            segmentsThisSession++
            policy.reset()
            callbacks.onResults(transcripts(segmentResults))
        }

        override fun onEndOfSegmentedSession() {
            if (!active) return
            closeMicStream()
            // We didn't stop it: the recogniser ended the session (e.g. its own time limit). Reopen it.
            Log.i(TAG, "Segmented session ended by the recogniser after $segmentsThisSession segment(s); restarting")
            restartAfter(VoiceRetryPolicy.QUIET_RESTART_MILLIS)
        }

        override fun onResults(results: Bundle?) {
            if (!active) return
            if (sessionSegmented && segmentsThisSession == 0 && transcripts(results).any { it.isNotBlank() }) {
                // Speech came back as one whole-session result, not segments: segmented mode is ignored.
                segmentedSupported = false
                Log.i(TAG, "Recogniser ignored the segmented session; using quiet restarts")
            }
            policy.reset()
            if (!continuous) active = false
            callbacks.onResults(transcripts(results))
            // The callback may have stopped us (e.g. "stop listening"); only restart if still on.
            if (active && continuous) restartAfter(VoiceRetryPolicy.QUIET_RESTART_MILLIS)
        }

        override fun onError(error: Int) {
            if (!active) return
            closeMicStream()
            val kind = VoiceErrorKind.fromAndroidCode(error)
            Log.i(TAG, "Recogniser error $error ($kind), segmented=$sessionSegmented, ready=$sessionReady")
            if (sessionSegmented && !sessionReady && kind != VoiceErrorKind.NO_PERMISSION &&
                ++segmentedStartFailures >= SEGMENTED_START_ATTEMPTS
            ) {
                // The segmented session never got going: assume it isn't supported here.
                segmentedSupported = false
                Log.i(TAG, "Segmented sessions keep failing to start; using quiet restarts")
            }
            handleError(kind)
        }

        override fun onBeginningOfSpeech() = Unit
        override fun onRmsChanged(rmsdB: Float) = Unit
        override fun onBufferReceived(buffer: ByteArray?) = Unit
        override fun onPartialResults(partialResults: Bundle?) = Unit
        override fun onEvent(eventType: Int, params: Bundle?) = Unit
    }

    private fun transcripts(bundle: Bundle?): List<String> =
        bundle?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty()

    private fun handleError(kind: VoiceErrorKind) {
        if (kind == VoiceErrorKind.LANGUAGE_UNAVAILABLE && usingOnDevice) {
            // The on-device model doesn't cover this language: switch to the standard recogniser once.
            preferOnDevice = false
            releaseRecognizer()
            restartAfter(0)
            return
        }
        when (val decision = policy.onError(kind, continuous)) {
            is VoiceRetryPolicy.Decision.Retry -> {
                // A recogniser that reported a client/busy/server error is often stuck; start a fresh one.
                if (kind != VoiceErrorKind.NO_MATCH && kind != VoiceErrorKind.SPEECH_TIMEOUT) releaseRecognizer()
                restartAfter(decision.delayMillis)
            }
            is VoiceRetryPolicy.Decision.Stop -> giveUp(decision.message)
        }
    }

    private fun restartAfter(delayMillis: Long) {
        restarts.postDelayed(::startSession, delayMillis)
    }

    private fun giveUp(message: String) {
        active = false
        restarts.removeCallbacksAndMessages(null)
        closeMicStream()
        releaseRecognizer()
        muter?.unmuteNow()
        callbacks.onStopped(message)
    }

    private fun releaseRecognizer() {
        recognizer?.let { runCatching { it.cancel() }; runCatching { it.destroy() } }
        recognizer = null
    }

    private fun logPath() {
        val path = when {
            !continuous -> "single command"
            sessionSegmented -> "segmented session"
            else -> "quiet restarts"
        } + if (usingOnDevice) " (on-device recogniser)" else " (standard recogniser)"
        if (path != loggedPath) {
            loggedPath = path
            Log.i(TAG, "Voice scoring path: $path, API ${Build.VERSION.SDK_INT}")
        }
    }

    private fun checkMainThread() {
        check(Looper.myLooper() == Looper.getMainLooper()) { "VoiceScoreListener must be used on the main thread." }
    }

    private companion object {
        const val TAG = "VoiceScore"
        /** Long enough for any match; the session is restarted quietly if the recogniser ends it sooner. */
        const val SEGMENTED_SESSION_MILLIS = 4 * 60 * 60 * 1000L
        const val SEGMENTED_START_ATTEMPTS = 2
        const val FALLBACK_MINIMUM_LENGTH_MILLIS = 15_000L
        const val FALLBACK_SILENCE_MILLIS = 2_000L
        /** Longest the beep stream stays muted waiting for the recogniser to become ready. */
        const val START_MUTE_MAX_MILLIS = 2_000L
        const val UNMUTE_AFTER_READY_MILLIS = 400L
        const val STOP_MUTE_MILLIS = 600L
    }
}

/**
 * The app's own microphone recording, streamed as 16 kHz mono 16-bit PCM through a pipe whose read
 * end ([recogniserEnd]) is handed to the recogniser as `EXTRA_AUDIO_SOURCE`. A background thread
 * copies audio until [close] (or until the recogniser closes its end). Audio only passes through
 * memory to the recogniser; it is never stored.
 */
private class MicStream private constructor(
    private val record: AudioRecord,
    val recogniserEnd: ParcelFileDescriptor,
    private val appEnd: ParcelFileDescriptor
) {
    @Volatile private var running = true

    private val worker = thread(name = "VoiceScoreMic", isDaemon = true) {
        val buffer = ByteArray(CHUNK_BYTES)
        val out = ParcelFileDescriptor.AutoCloseOutputStream(appEnd)
        try {
            record.startRecording()
            while (running) {
                val read = record.read(buffer, 0, buffer.size)
                if (read < 0) break
                if (read > 0) out.write(buffer, 0, read)
            }
        } catch (e: IOException) {
            // The recogniser closed its end of the pipe.
        } catch (e: IllegalStateException) {
            // The microphone couldn't start (e.g. another app is using it).
        } finally {
            runCatching { record.stop() }
            record.release()
            runCatching { out.close() }
        }
    }

    /** Stops recording and closes the stream; the recogniser sees the end of its audio. */
    fun close() {
        running = false
        runCatching { recogniserEnd.close() }
    }

    companion object {
        const val SAMPLE_RATE = 16_000
        private const val CHUNK_BYTES = SAMPLE_RATE / 10 * 2 // 100 ms of audio

        /** Starts recording, or returns null if the microphone isn't available. Needs RECORD_AUDIO. */
        @SuppressLint("MissingPermission") // Voice scoring only starts once the permission is granted.
        fun open(): MicStream? {
            val minBuffer = AudioRecord.getMinBufferSize(SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
            if (minBuffer <= 0) return null
            val record = runCatching {
                AudioRecord(
                    MediaRecorder.AudioSource.VOICE_RECOGNITION, SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT, maxOf(minBuffer, CHUNK_BYTES * 4)
                )
            }.getOrNull() ?: return null
            if (record.state != AudioRecord.STATE_INITIALIZED) {
                record.release()
                return null
            }
            val pipe = runCatching { ParcelFileDescriptor.createPipe() }.getOrNull() ?: run {
                record.release()
                return null
            }
            return MicStream(record, recogniserEnd = pipe[0], appEnd = pipe[1])
        }
    }
}

/**
 * Mutes the one stream the recogniser's start/stop sound plays on, briefly, and always unmutes:
 * after a short timeout, on [unmuteNow] (stop/destroy), when the app starts speaking, and before an
 * uncaught exception crashes the app. If the process is killed outright while muted (force stop,
 * reinstall, low memory), a flag saved before muting lets [recoverLeftoverMute] unmute on the next
 * launch. It never touches a stream the user had already muted, and never mutes while the app is
 * speaking a confirmation.
 */
internal class BeepMuter(context: Context) {
    private val audio = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val handler = Handler(Looper.getMainLooper())
    private var mutedByUs = false

    /** While true, nothing is muted (and any current mute is lifted). */
    var appSpeaking = false
        set(value) {
            field = value
            if (value) unmuteNow()
        }

    /** Mutes the beep stream for [millis], extending any current mute. */
    fun muteFor(millis: Long) {
        val audio = audio ?: return
        if (appSpeaking) return
        if (!mutedByUs) {
            val alreadyMuted = runCatching { audio.isStreamMute(BEEP_STREAM) }.getOrDefault(true)
            if (alreadyMuted) return
            installCrashGuard()
            // Saved first (synchronously), so even a killed process can't leave the stream muted for good.
            prefs.edit().putBoolean(KEY_MUTED, true).commit()
            mutedByUs = runCatching { audio.adjustStreamVolume(BEEP_STREAM, AudioManager.ADJUST_MUTE, 0) }.isSuccess
            if (!mutedByUs) {
                prefs.edit().remove(KEY_MUTED).apply()
                return
            }
            synchronized(mutedNow) { mutedNow += this }
        }
        handler.removeCallbacksAndMessages(null)
        handler.postDelayed(::unmuteNow, millis)
    }

    /** If muted, unmutes after [millis] instead of later. */
    fun shortenMute(millis: Long) {
        if (!mutedByUs) return
        handler.removeCallbacksAndMessages(null)
        handler.postDelayed(::unmuteNow, millis)
    }

    fun unmuteNow() {
        handler.removeCallbacksAndMessages(null)
        if (!mutedByUs) return
        mutedByUs = false
        synchronized(mutedNow) { mutedNow -= this }
        runCatching { audio?.adjustStreamVolume(BEEP_STREAM, AudioManager.ADJUST_UNMUTE, 0) }
        prefs.edit().remove(KEY_MUTED).apply()
    }

    private fun installCrashGuard() {
        if (crashGuardInstalled) return
        crashGuardInstalled = true
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            // Called on the crashing thread, so unmute directly rather than through the main handler.
            val muted = synchronized(mutedNow) { mutedNow.toList().also { mutedNow.clear() } }
            muted.forEach { runCatching { it.audio?.adjustStreamVolume(BEEP_STREAM, AudioManager.ADJUST_UNMUTE, 0) } }
            previous?.uncaughtException(thread, error)
        }
    }

    companion object {
        /**
         * The stream the recogniser's start/stop sounds play on. On a Pixel 7 (Android 17) they're
         * `USAGE_NOTIFICATION_EVENT` players, i.e. the notification stream; spoken confirmations use
         * the media stream, so they're never silenced by this.
         */
        const val BEEP_STREAM = AudioManager.STREAM_NOTIFICATION
        private const val PREFS = "voice_scoring_audio"
        private const val KEY_MUTED = "beep_stream_muted"

        /** Call at launch: unmutes the beep stream if a previous process was killed while muting it. */
        fun recoverLeftoverMute(context: Context) {
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            if (!prefs.getBoolean(KEY_MUTED, false)) return
            val audio = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            runCatching { audio?.adjustStreamVolume(BEEP_STREAM, AudioManager.ADJUST_UNMUTE, 0) }
            prefs.edit().remove(KEY_MUTED).apply()
        }

        private var crashGuardInstalled = false
        /** Muters holding a mute right now, for the crash guard. */
        private val mutedNow = mutableSetOf<BeepMuter>()
    }
}
