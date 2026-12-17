package com.example.badmintonbuddy

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.SoundPool
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings as SystemSettings
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import java.io.File
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

private const val TAG = "DrillSounds"

/**
 * Drill sounds on Android. Text-to-speech starts with an unpredictable delay, so it is never used live:
 * every phrase is rendered once to a WAV file, trimmed of silence, and played from memory by a
 * [SoundPool]. Clips are cached in `cacheDir/spoken_cues/<voice key>/`.
 *
 * All state here is touched only on the main thread; file work happens on [Dispatchers.IO].
 */
actual object PlatformDrillSounds : DrillSounds {
    private const val PREFS = "drill_sounds"
    private const val KEY_LAST_VOICE = "last_voice_key"
    private const val INDEX = "index.txt"
    private const val OLD_POOL_RELEASE_MILLIS = 3_000L

    private class Clips(
        val key: String,
        val pool: SoundPool,
        val ids: Map<String, Int>,
        val millis: Map<String, Long>
    )

    private val main = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val context: Context? get() = AndroidAppContext.applicationContext

    /** Spoken like a sat-nav: follows the media volume and lets other apps' music duck under it. */
    private val attributes: AudioAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()

    private var clips: Clips? = null
    private var currentStream = 0
    private var refreshing: Deferred<Boolean>? = null
    private var tickPool: SoundPool? = null
    private var tickId = 0
    private var tickReady = false

    private val _clipsVersion = MutableStateFlow(0)
    override val clipsVersion: StateFlow<Int> = _clipsVersion.asStateFlow()
    override val spokenSupported: Boolean = true

    override suspend fun prepare(): Boolean = withContext(Dispatchers.Main.immediate) {
        // The last voice's clips load in a moment; the voice itself is checked when a screen refreshes.
        clips != null || loadLastUsed() || refresh()
    }

    override suspend fun refresh(): Boolean = withContext(Dispatchers.Main.immediate) {
        // Runs in this object's own scope, so a caller that stops waiting doesn't abandon the render.
        val job = refreshing?.takeIf { it.isActive } ?: scope.async {
            try {
                renderAndLoad()
            } catch (e: Exception) {
                Log.w(TAG, "Unable to prepare spoken calls", e)
                false
            } || clips != null
        }.also { refreshing = it }
        job.await()
    }

    private suspend fun loadLastUsed(): Boolean {
        val app = context ?: return false
        val key = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_LAST_VOICE, null) ?: return false
        return try {
            load(File(cacheRoot(app), key), key)
        } catch (e: Exception) {
            Log.w(TAG, "Cached calls couldn't be loaded", e)
            false
        }
    }

    private fun cacheRoot(app: Context) = File(app.cacheDir, "spoken_cues")

    // --- Rendering ---

    private suspend fun renderAndLoad(): Boolean {
        val app = context ?: return false
        val ready = CompletableDeferred<Int>()
        val engine = TextToSpeech(app) { status -> ready.complete(status) }
        try {
            if (withTimeoutOrNull(8_000L) { ready.await() } != TextToSpeech.SUCCESS) return false
            val key = withContext(Dispatchers.IO) { selectVoice(app, engine) } ?: return false
            if (clips?.key == key) return true
            val dir = File(cacheRoot(app), key)
            if (load(dir, key) || (render(engine, dir) && load(dir, key))) {
                app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY_LAST_VOICE, key).apply()
                withContext(Dispatchers.IO) {
                    cacheRoot(app).listFiles()?.filter { it.name != key }?.forEach { it.deleteRecursively() }
                }
                return true
            }
            return false
        } finally {
            engine.shutdown()
        }
    }

    /**
     * Uses the phone's default voice when it speaks English (the calls are English), otherwise an
     * English one. Returns a cache key that changes with the engine, voice, language, rate or pitch.
     */
    private fun selectVoice(app: Context, engine: TextToSpeech): String? {
        fun isEnglish(locale: Locale?) = locale?.language == "en" || locale?.language == "eng"
        val preferred = runCatching { engine.defaultVoice }.getOrNull()
        val usable = if (isEnglish(preferred?.locale)) {
            engine.setVoice(preferred) == TextToSpeech.SUCCESS
        } else {
            listOf(Locale.UK, Locale.US).any { engine.setLanguage(it) >= TextToSpeech.LANG_AVAILABLE }
        }
        if (!usable) return null
        val voice = runCatching { engine.voice }.getOrNull()
        val rate = SystemSettings.Secure.getInt(app.contentResolver, SystemSettings.Secure.TTS_DEFAULT_RATE, 100)
        val pitch = SystemSettings.Secure.getInt(app.contentResolver, SystemSettings.Secure.TTS_DEFAULT_PITCH, 100)
        val description = listOf(
            CuePhrases.VERSION, engine.defaultEngine, voice?.name, voice?.locale?.toLanguageTag(), rate, pitch
        ).joinToString("|")
        return UUID.nameUUIDFromBytes(description.toByteArray()).toString()
    }

    /** Renders every phrase into [dir]. The folder only appears once it is complete. */
    private suspend fun render(engine: TextToSpeech, dir: File): Boolean = withContext(Dispatchers.IO) {
        val pending = ConcurrentHashMap<String, CompletableDeferred<Boolean>>()
        engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            private fun finish(id: String?, ok: Boolean) { id?.let { pending[it] }?.complete(ok) }
            override fun onStart(utteranceId: String?) = Unit
            override fun onDone(utteranceId: String?) = finish(utteranceId, true)
            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) = finish(utteranceId, false)
            override fun onError(utteranceId: String?, errorCode: Int) = finish(utteranceId, false)
            override fun onStop(utteranceId: String?, interrupted: Boolean) = finish(utteranceId, false)
        })
        val staging = File(dir.parentFile, "${dir.name}.tmp")
        staging.deleteRecursively()
        dir.deleteRecursively()
        if (!staging.mkdirs()) return@withContext false
        try {
            val index = StringBuilder()
            for (phrase in CuePhrases.ALL) {
                val file = File(staging, "${phrase.id}.wav")
                val done = CompletableDeferred<Boolean>().also { pending[phrase.id] = it }
                if (engine.synthesizeToFile(phrase.text, null, file, phrase.id) != TextToSpeech.SUCCESS) return@withContext false
                if (withTimeoutOrNull(10_000L) { done.await() } != true) {
                    Log.w(TAG, "Rendering '${phrase.text}' failed")
                    return@withContext false
                }
                val clip = WavClip.trimSilence(file.readBytes()) ?: return@withContext false
                val millis = WavClip.durationMillis(clip) ?: return@withContext false
                file.writeBytes(clip)
                index.append(phrase.id).append('=').append(millis).append('\n')
            }
            File(staging, INDEX).writeText(index.toString())
            staging.renameTo(dir)
        } finally {
            staging.deleteRecursively()
        }
    }

    /** Loads a complete folder into a new pool and swaps it in. False if anything is missing. */
    private suspend fun load(dir: File, key: String): Boolean {
        val millis = withContext(Dispatchers.IO) {
            val index = File(dir, INDEX).takeIf { it.isFile }?.readLines().orEmpty()
                .mapNotNull { line -> line.substringAfter('=').toLongOrNull()?.let { line.substringBefore('=') to it } }
                .toMap()
            index.takeIf { CuePhrases.ALL.all { p -> p.id in index && File(dir, "${p.id}.wav").isFile } }
        } ?: return false

        val pool = SoundPool.Builder().setMaxStreams(2).setAudioAttributes(attributes).build()
        // Load results are posted to this (main) thread, so they can't arrive before the ids are known.
        val results = HashMap<Int, CompletableDeferred<Boolean>>()
        pool.setOnLoadCompleteListener { _, id, status -> results[id]?.complete(status == 0) }
        val ids = CuePhrases.ALL.associate { phrase ->
            val id = pool.load(File(dir, "${phrase.id}.wav").path, 1)
            results[id] = CompletableDeferred()
            phrase.id to id
        }
        val loaded = try {
            withTimeoutOrNull(10_000L) { results.values.all { it.await() } } == true
        } catch (e: Exception) {
            pool.release()
            throw e
        }
        if (!loaded) {
            pool.release()
            return false
        }
        // A call from the old set may still be playing.
        clips?.let { old -> main.postDelayed({ old.pool.release() }, OLD_POOL_RELEASE_MILLIS) }
        currentStream = 0
        clips = Clips(key, pool, ids, millis)
        _clipsVersion.value++
        return true
    }

    // --- Playing ---

    override fun clipMillis(phrase: CuePhrase): Long? = clips?.millis?.get(phrase.id)

    override fun play(phrase: CuePhrase, left: Float, right: Float, lowerMusic: Boolean): Boolean {
        val set = clips ?: return false
        val id = set.ids[phrase.id] ?: return false
        if (currentStream != 0) set.pool.stop(currentStream)
        currentStream = set.pool.play(id, left, right, 1, 0, 1f)
        if (currentStream == 0) return false
        // Requested just after the call starts, so a slow focus request can't delay the cue.
        if (lowerMusic) MusicDucker.duckFor(set.millis[phrase.id] ?: 0L)
        return true
    }

    override fun stop() {
        if (currentStream != 0) clips?.pool?.stop(currentStream)
        currentStream = 0
        MusicDucker.release()
    }

    override fun beep() = PlatformAudioPlayer.playSound("beep.mp3")

    override fun prepareTick() {
        val app = context ?: return
        if (tickPool != null) return
        val pool = SoundPool.Builder().setMaxStreams(1).setAudioAttributes(attributes).build()
        tickPool = pool
        pool.setOnLoadCompleteListener { _, _, status -> tickReady = status == 0 }
        scope.launch {
            try {
                val file = File(app.cacheDir, "split_step_tick.wav")
                withContext(Dispatchers.IO) { file.writeBytes(WavClip.tick()) }
                tickId = pool.load(file.path, 1)
            } catch (e: Exception) {
                Log.w(TAG, "Unable to load the split-step tick", e)
                pool.release()
                tickPool = null
            }
        }
    }

    override fun tick() {
        if (tickReady) tickPool?.play(tickId, 1f, 1f, 1, 0, 1f)
    }

    /** Holds "may duck" audio focus for exactly as long as a call plays. Main thread only. */
    private object MusicDucker {
        private const val TAIL_MILLIS = 50L
        private val listener = AudioManager.OnAudioFocusChangeListener { }
        private var held = false
        private val abandon = Runnable { release() }

        private val request: AudioFocusRequest? by lazy {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) null else
                AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                    .setAudioAttributes(attributes)
                    .setOnAudioFocusChangeListener(listener, main)
                    .build()
        }

        private val manager: AudioManager?
            get() = context?.getSystemService(Context.AUDIO_SERVICE) as? AudioManager

        fun duckFor(millis: Long) {
            main.removeCallbacks(abandon)
            if (!held) {
                held = runCatching { requestFocus() }.getOrNull() == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
            }
            if (held) main.postDelayed(abandon, millis + TAIL_MILLIS)
        }

        fun release() {
            main.removeCallbacks(abandon)
            if (!held) return
            held = false
            runCatching { abandonFocus() }
        }

        @Suppress("DEPRECATION")
        private fun requestFocus(): Int? {
            val focus = request
            return if (focus != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                manager?.requestAudioFocus(focus)
            } else {
                manager?.requestAudioFocus(
                    listener, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK
                )
            }
        }

        @Suppress("DEPRECATION")
        private fun abandonFocus() {
            val focus = request
            if (focus != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                manager?.abandonAudioFocusRequest(focus)
            } else {
                manager?.abandonAudioFocus(listener)
            }
        }
    }
}
