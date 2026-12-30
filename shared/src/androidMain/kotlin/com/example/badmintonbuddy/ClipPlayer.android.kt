package com.example.badmintonbuddy

import android.app.ActivityManager
import android.content.Context
import android.media.MediaCodecList
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.view.TextureView
import androidx.annotation.OptIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.SeekParameters
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext

/**
 * Feeds ExoPlayer from an [EncryptedClipReader]. Decrypted bytes go straight from the reader's memory
 * to the player's: no cache is configured, so nothing is written to disk.
 */
@OptIn(UnstableApi::class)
internal class EncryptedClipMediaSource(private val reader: EncryptedClipReader) : BaseDataSource(false) {
    private var position = 0L
    private var remaining = 0L
    private var uri: Uri? = null

    override fun open(dataSpec: DataSpec): Long {
        transferInitializing(dataSpec)
        if (dataSpec.position > reader.size) throw IOException("Read past the end of the clip.")
        position = dataSpec.position
        remaining = reader.size - position
        if (dataSpec.length != C.LENGTH_UNSET.toLong()) remaining = minOf(remaining, dataSpec.length)
        uri = dataSpec.uri
        transferStarted(dataSpec)
        return remaining
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (remaining == 0L) return C.RESULT_END_OF_INPUT
        val count = reader.readAt(position, buffer, offset, minOf(length.toLong(), remaining).toInt())
        if (count <= 0) return C.RESULT_END_OF_INPUT
        position += count
        remaining -= count
        bytesTransferred(count)
        return count
    }

    override fun getUri(): Uri? = uri

    /** The reader stays open for the next read; [ExoClipPlayer.release] closes it. */
    override fun close() {
        if (uri != null) {
            uri = null
            transferEnded()
        }
    }
}

/** [ClipPlayer] on Media3 ExoPlayer. Used from the main thread only. */
@OptIn(UnstableApi::class)
internal class ExoClipPlayer(context: Context, private val paired: Boolean) : ClipPlayer {
    override var ready by mutableStateOf(false)
        private set
    override var error by mutableStateOf<String?>(null)
        private set
    override var decoderFailed by mutableStateOf(false)
        private set
    override var playing by mutableStateOf(false)
        private set
    override var settled by mutableStateOf(false)
        private set
    override var ended by mutableStateOf(false)
        private set
    override var frameUs by mutableLongStateOf(0L)
        private set
    override var durationUs by mutableLongStateOf(0L)
        private set
    override var frameRate by mutableFloatStateOf(FrameTiming.FALLBACK_FPS)
        private set
    override var aspect by mutableFloatStateOf(16f / 9f)
        private set
    override var struggling by mutableStateOf(false)
        private set

    private var reader: EncryptedClipReader? = null
    private var view: TextureView? = null
    private var videoSize = VideoSize.UNKNOWN
    private var redrawUs: Long? = null
    private var speed = 1f
    private var released = false
    private var inForeground = true
    private val stepper = FrameStepper()
    private val main = Handler(Looper.getMainLooper())

    // Written on the playback thread for each frame, read on the main thread.
    @Volatile private var latestFrameUs = 0L
    private val publishFrame = Runnable {
        stepper.onFrame(latestFrameUs)
        frameUs = latestFrameUs
    }

    private val player: ExoPlayer = ExoPlayer.Builder(
        context,
        // A paired player must fail rather than fall back to a slow software decoder: the comparison
        // screen then plays the clips one after the other instead.
        DefaultRenderersFactory(context).setEnableDecoderFallback(!paired)
    ).setLoadControl(
        // The default buffer can pass 100 MB, too much decrypted video to hold for a local file.
        DefaultLoadControl.Builder()
            .setTargetBufferBytes(if (paired) PAIRED_BUFFER_BYTES else SINGLE_BUFFER_BYTES)
            .setPrioritizeTimeOverSizeThresholds(false)
            .build()
    ).setSeekParameters(SeekParameters.EXACT)
        .setHandleAudioBecomingNoisy(true)
        .build()

    init {
        if (paired) {
            // No sound: two soundtracks at once are no use, and without one both clips follow the same system clock.
            disableSound(true)
        }
        player.setVideoFrameMetadataListener { presentationTimeUs, _, _, _ ->
            latestFrameUs = presentationTimeUs
            main.removeCallbacks(publishFrame)
            main.post(publishFrame)
        }
        player.addListener(object : Player.Listener {
            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) = update()
            override fun onPlaybackStateChanged(playbackState: Int) {
                // Otherwise the player still means to play, and moving back from the end would start it.
                if (playbackState == Player.STATE_ENDED) player.pause()
                update()
            }

            override fun onVideoSizeChanged(size: VideoSize) {
                if (size.width <= 0 || size.height <= 0) return
                videoSize = size
                aspect = size.width * size.pixelWidthHeightRatio / size.height
            }

            override fun onSurfaceSizeChanged(width: Int, height: Int) {
                if (width > 0 && height > 0) redrawPausedFrame()
            }

            override fun onTracksChanged(tracks: Tracks) {
                val video = tracks.groups.firstOrNull { it.type == C.TRACK_TYPE_VIDEO && it.isSelected } ?: return
                frameRate = FrameTiming.cleanFrameRate(video.getTrackFormat(0).frameRate)
                stepper.frameDurationUs = FrameTiming.frameDurationUs(frameRate)
            }

            override fun onPlayerError(e: PlaybackException) {
                decoderFailed = e.errorCode in DECODER_ERRORS
                error = if (decoderFailed) "This phone couldn't decode the video." else "Playback failed. The clip may be damaged."
                update()
            }
        })
        player.addAnalyticsListener(object : AnalyticsListener {
            override fun onDroppedVideoFrames(eventTime: AnalyticsListener.EventTime, droppedFrames: Int, elapsedMs: Long) {
                if (player.isPlaying && FrameTiming.isStruggling(droppedFrames, elapsedMs, frameRate, speed)) struggling = true
            }
        })
    }

    private fun update() {
        val state = player.playbackState
        if (player.duration != C.TIME_UNSET) durationUs = player.duration * 1000
        ended = state == Player.STATE_ENDED
        settled = state == Player.STATE_READY || ended
        if (settled) {
            stepper.onSettled()
            if (durationUs > 0) ready = true
        }
        playing = player.playWhenReady && !ended && error == null
    }

    /** Starts loading; takes ownership of [source]. */
    fun open(source: EncryptedClipReader, autoPlay: Boolean) {
        if (released) {
            source.close()
            return
        }
        reader = source
        val factory = DataSource.Factory { EncryptedClipMediaSource(source) }
        player.setMediaSource(ProgressiveMediaSource.Factory(factory).createMediaSource(MediaItem.fromUri("clip://encrypted")))
        player.playWhenReady = autoPlay && inForeground
        player.prepare()
    }

    fun failToOpen() {
        error = "This clip can't be opened. It may be missing or damaged."
    }

    override fun positionUs(): Long {
        // The player estimates between updates, which can run past the end.
        val position = player.currentPosition * 1000
        return if (durationUs > 0) position.coerceAtMost(durationUs) else position
    }

    override fun play() {
        if (player.playbackState == Player.STATE_ENDED) seekMs(0)
        player.play()
    }

    override fun pause() = player.pause()

    override fun seekTo(us: Long) {
        stepper.onSeek(us)
        val duration = stepper.frameDurationUs
        val latest = if (durationUs > 0) FrameTiming.lastFrameSeekMs(durationUs, duration) else Long.MAX_VALUE
        seekMs(minOf(FrameTiming.seekMsNearest(us, duration), latest))
    }

    override fun step(forward: Boolean) {
        player.pause()
        seekMs(stepper.step(forward, durationUs))
    }

    private fun seekMs(ms: Long) {
        player.seekTo(ms)
        update()
    }

    override fun setSpeed(speed: Float) {
        this.speed = speed
        player.playbackParameters = PlaybackParameters(speed)
        // Slowed-down sound is only noise, and stretching it costs work the picture needs, so leave the sound out.
        if (!paired) disableSound(speed < 1f)
    }

    private fun disableSound(disabled: Boolean) {
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, disabled).build()
    }

    override fun beginScrub() {
        player.isScrubbingModeEnabled = true
    }

    override fun endScrub() {
        player.isScrubbingModeEnabled = false
    }

    override fun captureFrame(): ImageBitmap? {
        val texture = view?.takeIf { it.isAvailable } ?: return null
        if (videoSize.width <= 0 || videoSize.height <= 0) return null
        val width = videoSize.width * videoSize.pixelWidthHeightRatio
        val height = videoSize.height.toFloat()
        val shrink = minOf(1f, MAX_STILL_PX / maxOf(width, height))
        return runCatching {
            texture.getBitmap((width * shrink).toInt().coerceAtLeast(1), (height * shrink).toInt().coerceAtLeast(1))
        }.getOrNull()?.asImageBitmap()
    }

    fun attach(texture: TextureView) {
        // Attaching again would make the player rebuild its output surface on every recomposition.
        if (view === texture) return
        view = texture
        if (released) return
        if (ready && !player.playWhenReady) redrawUs = frameUs
        player.setVideoTextureView(texture)
    }

    /** A paused player shows its next frame on a new surface, so go back to the one that was showing. */
    private fun redrawPausedFrame() {
        val at = redrawUs ?: return
        redrawUs = null
        if (player.playWhenReady) return
        // The player ignores a seek to the position it is already at.
        player.seekTo(player.currentPosition + 1)
        seekTo(at)
    }

    fun detach(texture: TextureView) {
        if (view === texture) view = null
        if (!released) player.clearVideoTextureView(texture)
    }

    /** The app went to the background: stop, and give the decoder back to other apps. */
    fun onBackground() {
        inForeground = false
        if (reader == null || released) return
        player.pause()
        player.stop()
        update()
    }

    /** Back on screen: reload at the same frame, still paused. Also recovers a decoder lost meanwhile. */
    fun onForeground() {
        inForeground = true
        if (reader == null || released || player.playbackState != Player.STATE_IDLE) return
        if (error != null && !decoderFailed) return
        error = null
        decoderFailed = false
        player.prepare()
    }

    fun release() {
        released = true
        main.removeCallbacks(publishFrame)
        // Waits for the playback thread, so the reader is closed after the last read.
        player.release()
        runCatching { reader?.close() }
        reader = null
    }

    private companion object {
        const val SINGLE_BUFFER_BYTES = 32 * 1024 * 1024
        const val PAIRED_BUFFER_BYTES = 16 * 1024 * 1024
        const val MAX_STILL_PX = 1920f
        val DECODER_ERRORS = setOf(
            PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
            PlaybackException.ERROR_CODE_DECODER_QUERY_FAILED,
            PlaybackException.ERROR_CODE_DECODING_FAILED,
            PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES,
            PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED,
            PlaybackException.ERROR_CODE_DECODING_RESOURCES_RECLAIMED
        )
    }
}

@Composable
actual fun rememberClipPlayer(clipId: String, paired: Boolean): ClipPlayer {
    val context = LocalContext.current.applicationContext
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val player = remember(clipId, paired) { ExoClipPlayer(context, paired) }

    DisposableEffect(player, lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> player.onBackground()
                Lifecycle.Event.ON_START -> player.onForeground()
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    DisposableEffect(player) { onDispose { player.release() } }

    LaunchedEffect(player) {
        // Unwrapping the clip key touches the Keystore and disk, so keep it off the main thread.
        // clipFile() returns null for an id that isn't in the clip index, so arbitrary files can't be played.
        // NonCancellable: if the screen leaves mid-open, the result is still returned and closed below
        // instead of being dropped with its file handle still open.
        val source = withContext(Dispatchers.IO + NonCancellable) {
            // By now any app a still was shared to has read it.
            clearSharedStills(context)
            runCatching { PracticeClipStore.clipFile(clipId)?.let(::EncryptedClipReader) }.getOrNull()
        }
        when {
            source == null -> player.failToOpen()
            !currentCoroutineContext().isActive -> source.close()
            else -> player.open(source, autoPlay = !paired)
        }
    }
    return player
}

@Composable
actual fun ClipVideoSurface(player: ClipPlayer, mirrored: Boolean, modifier: Modifier) {
    val exo = player as ExoClipPlayer
    AndroidView(
        modifier = modifier,
        factory = { context -> TextureView(context) },
        update = { texture ->
            // Flips the view, not the video, so captureFrame() always returns the original picture.
            texture.scaleX = if (mirrored) -1f else 1f
            exo.attach(texture)
        },
        onRelease = { texture -> exo.detach(texture) }
    )
}

actual fun canPlayTwoClips(): Boolean {
    val context = AndroidAppContext.applicationContext ?: return false
    val memory = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
    if (memory != null) {
        val info = ActivityManager.MemoryInfo().also(memory::getMemoryInfo)
        if (memory.isLowRamDevice || info.lowMemory) return false
    }
    // Every Android phone must decode H.264, so it stands in for whatever the clips use. The real test
    // is starting both players: if one can't get a decoder, the screen falls back then.
    return runCatching {
        MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos
            .filter { !it.isEncoder && VIDEO_H264 in it.supportedTypes }
            .any { it.getCapabilitiesForType(VIDEO_H264).maxSupportedInstances >= 2 }
    }.getOrDefault(true)
}

private const val VIDEO_H264 = "video/avc"
