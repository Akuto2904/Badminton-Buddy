package com.example.badmintonbuddy

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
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
 * [SoundPool]. Clips are cached in `cacheDir/spoken_cues/<voice key>/`, with the optional packs of
 * [CuePack] next to it in `<voice key>.<pack>/`.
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
        val packs: Set<CuePack>,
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
    private var refreshingPacks: Set<CuePack> = emptySet()
    private var tickPool: SoundPool? = null
    private var tickId = 0
    private var tickReady = false

    private val _clipsVersion = MutableStateFlow(0)
    override val clipsVersion: StateFlow<Int> = _clipsVersion.asStateFlow()
    override val spokenSupported: Boolean = true

    private fun loaded(packs: Set<CuePack>) = clips?.packs?.containsAll(packs) == true

    override suspend fun prepare(packs: Set<CuePack>): Boolean = withContext(Dispatchers.Main.immediate) {
        // The last voice's clips load in a moment; the voice itself is checked when a screen refreshes.
        loaded(packs) || loadLastUsed(packs) || refresh(packs)
    }

    override suspend fun refresh(packs: Set<CuePack>): Boolean = withContext(Dispatchers.Main.immediate) {
        // A render that is already running may be for fewer packs; let it finish, then add the rest.
        while (true) {
            val running = refreshing?.takeIf { it.isActive } ?: break
            val covered = refreshingPacks.containsAll(packs)
            val result = running.await()
            if (covered) return@withContext result
        }
        refreshingPacks = packs
        // Runs in this object's own scope, so a caller that stops waiting doesn't abandon the render.
        val job = scope.async {
            try {
                renderAndLoad(packs)
            } catch (e: Exception) {
                Log.w(TAG, "Unable to prepare spoken calls", e)
                false
            } || clips != null
        }.also { refreshing = it }
        job.await()
    }

    private suspend fun loadLastUsed(packs: Set<CuePack>): Boolean {
        val app = context ?: return false
        val key = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_LAST_VOICE, null) ?: return false
        return try {
            load(cacheRoot(app), key, packs)
        } catch (e: Exception) {
            Log.w(TAG, "Cached calls couldn't be loaded", e)
            false
        }
    }

    private fun cacheRoot(app: Context) = File(app.cacheDir, "spoken_cues")

    /** The core clips keep the folder earlier builds used, so an update doesn't render them again. */
    private fun packDir(root: File, key: String, pack: CuePack) =
        File(root, if (pack == CuePack.CORE) key else "$key.${pack.name.lowercase()}")

    // --- Rendering ---

    private suspend fun renderAndLoad(packs: Set<CuePack>): Boolean {
        val app = context ?: return false
        val ready = CompletableDeferred<Int>()
        val engine = TextToSpeech(app) { status -> ready.complete(status) }
        try {
            if (withTimeoutOrNull(8_000L) { ready.await() } != TextToSpeech.SUCCESS) return false
            val key = withContext(Dispatchers.IO) { selectVoice(app, engine) } ?: return false
            if (clips?.key == key && loaded(packs)) return true
            val root = cacheRoot(app)
            if (load(root, key, packs) || (renderMissing(engine, root, key, packs) && load(root, key, packs))) {
                app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY_LAST_VOICE, key).apply()
                withContext(Dispatchers.IO) {
                    cacheRoot(app).listFiles()?.filter { it.name.substringBefore('.') != key }?.forEach { it.deleteRecursively() }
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

    private suspend fun renderMissing(engine: TextToSpeech, root: File, key: String, packs: Set<CuePack>): Boolean =
        packs.sorted().all { pack ->
            val dir = packDir(root, key, pack)
            withContext(Dispatchers.IO) { readIndex(dir, pack) } != null || render(engine, dir, pack.phrases)
        }

    /** Renders [phrases] into [dir]. The folder only appears once it is complete. */
    private suspend fun render(engine: TextToSpeech, dir: File, phrases: List<CuePhrase>): Boolean = withContext(Dispatchers.IO) {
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
            for (phrase in phrases) {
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

    /** Clip lengths of a complete pack folder, or null if anything is missing. */
    private fun readIndex(dir: File, pack: CuePack): Map<String, Long>? {
        val index = File(dir, INDEX).takeIf { it.isFile }?.readLines().orEmpty()
            .mapNotNull { line -> line.substringAfter('=').toLongOrNull()?.let { line.substringBefore('=') to it } }
            .toMap()
        return index.takeIf { pack.phrases.all { p -> p.id in index && File(dir, "${p.id}.wav").isFile } }
    }

    /** Loads complete pack folders into one new pool and swaps it in. False if anything is missing. */
    private suspend fun load(root: File, key: String, packs: Set<CuePack>): Boolean {
        val millis = withContext(Dispatchers.IO) {
            packs.fold(emptyMap<String, Long>() as Map<String, Long>?) { all, pack ->
                all?.let { readIndex(packDir(root, key, pack), pack)?.plus(it) }
            }
        } ?: return false

        val pool = SoundPool.Builder().setMaxStreams(2).setAudioAttributes(attributes).build()
        // Load results are posted to this (main) thread, so they can't arrive before the ids are known.
        val results = HashMap<Int, CompletableDeferred<Boolean>>()
        pool.setOnLoadCompleteListener { _, id, status -> results[id]?.complete(status == 0) }
        val ids = packs.flatMap { pack -> pack.phrases.map { packDir(root, key, pack) to it } }.associate { (dir, phrase) ->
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
        clips = Clips(key, packs, pool, ids, millis)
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

    override fun playsOverBluetooth(): Boolean {
        val manager = context?.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return false
        return runCatching { outputTypes(manager).any { it in bluetoothTypes } }.getOrDefault(false)
    }

    private fun outputTypes(manager: AudioManager): List<Int> =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            // Where the calls and the beep really go.
            listOf(attributes, beepAttributes).flatMap { manager.getAudioDevicesForAttributes(it) }.map { it.type }
        } else {
            // Older phones only list what is connected; media goes to a connected Bluetooth device by default.
            manager.getDevices(AudioManager.GET_DEVICES_OUTPUTS).map { it.type }
        }

    private val beepAttributes by lazy {
        AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build()
    }

    /** SCO is left out: phones list it whenever a headset is paired for calls, and drills never use it. */
    private val bluetoothTypes: Set<Int> = buildSet {
        add(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) add(AudioDeviceInfo.TYPE_HEARING_AID)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            add(AudioDeviceInfo.TYPE_BLE_HEADSET)
            add(AudioDeviceInfo.TYPE_BLE_SPEAKER)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) add(AudioDeviceInfo.TYPE_BLE_BROADCAST)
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
