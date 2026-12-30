package com.example.badmintonbuddy

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap

/** iOS fallback: practice-clip recording isn't implemented yet; the section explains this instead of failing. */
actual object PracticeClipStore {
    actual val isSupported: Boolean = false
    actual suspend fun list(): List<PracticeClip> = emptyList()
    actual suspend fun update(clip: PracticeClip) = Unit
    actual suspend fun saveReview(id: String, review: ClipReview) = Unit
    actual suspend fun delete(id: String) = Unit
    actual suspend fun deleteAll() = Unit
    actual fun formatDate(millis: Long): String = PracticeClipRules.formatUtcDate(millis)
}

@Composable
actual fun rememberClipRecorder(onResult: (ClipCaptureResult) -> Unit): ClipRecorder = remember {
    ClipRecorder(unavailableReason = "Recording practice clips is currently available on Android only.") {
        onResult(ClipCaptureResult.Failed("Recording practice clips is currently available on Android only."))
    }
}

@Composable
actual fun rememberClipUploader(onPicked: (suspend () -> PracticeClip) -> Unit): ClipRecorder = remember {
    ClipRecorder(unavailableReason = "Upload is available on Android") {
        onPicked { throw ClipImportException("Upload is available on Android") }
    }
}

/** iOS has no clip playback yet, so every control is inert and [error] says why. */
private object UnavailableClipPlayer : ClipPlayer {
    override val ready = false
    override val error = "Playback is currently available on Android only."
    override val decoderFailed = false
    override val playing = false
    override val settled = false
    override val ended = false
    override val frameUs = 0L
    override val durationUs = 0L
    override val frameRate = FrameTiming.FALLBACK_FPS
    override val aspect = 16f / 9f
    override val struggling = false
    override fun positionUs() = 0L
    override fun play() = Unit
    override fun pause() = Unit
    override fun seekTo(us: Long) = Unit
    override fun step(forward: Boolean) = Unit
    override fun setSpeed(speed: Float) = Unit
    override fun beginScrub() = Unit
    override fun endScrub() = Unit
    override fun captureFrame(): ImageBitmap? = null
}

@Composable
actual fun rememberClipPlayer(clipId: String, paired: Boolean): ClipPlayer = UnavailableClipPlayer

@Composable
actual fun ClipVideoSurface(player: ClipPlayer, mirrored: Boolean, modifier: Modifier) {
    Box(modifier)
}

actual fun canPlayTwoClips(): Boolean = false

@Composable
actual fun rememberStillSharer(): suspend (ImageBitmap) -> String? =
    remember { { "Sharing stills is currently available on Android only." } }
