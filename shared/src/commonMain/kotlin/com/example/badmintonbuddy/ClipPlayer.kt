package com.example.badmintonbuddy

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap

/**
 * Plays one encrypted clip, decrypting it in memory only. State properties are Compose state, so
 * reading them in a composable keeps it up to date. Times are in microseconds.
 */
@Stable
interface ClipPlayer {
    /** The clip is open and its length, size and frame rate are known. */
    val ready: Boolean
    /** Why the clip can't be played, in words for the user. */
    val error: String?
    /** [error] came from the phone's video decoder, e.g. because another player is using it. */
    val decoderFailed: Boolean
    /** Playing, or about to once the video has loaded. */
    val playing: Boolean
    /** Every seek has finished and the right frame is on screen. */
    val settled: Boolean
    /** Playback has reached the end of the clip. */
    val ended: Boolean
    /** Timestamp of the frame on screen. */
    val frameUs: Long
    val durationUs: Long
    val frameRate: Float
    /** Width ÷ height of the picture as shown. */
    val aspect: Float
    /** The phone is dropping many frames of this clip. */
    val struggling: Boolean

    /** Where the playback clock is now; moves on between frames. Not Compose state. */
    fun positionUs(): Long
    fun play()
    fun pause()
    /** Shows the frame nearest [us]. */
    fun seekTo(us: Long)
    fun step(forward: Boolean)
    fun setSpeed(speed: Float)
    /** Between these calls seeks are tuned for dragging: the picture follows the finger. */
    fun beginScrub()
    fun endScrub()
    /** The frame on screen at the video's own resolution (long side at most 1920), or null. */
    fun captureFrame(): ImageBitmap?
}

val ClipPlayer.frameDurationUs: Long get() = FrameTiming.frameDurationUs(frameRate)

/**
 * A player for [clipId], released when it leaves the composition and paused when the app goes to the
 * background. With [paired] it has no sound and buffers less, so two can run together.
 */
@Composable
expect fun rememberClipPlayer(clipId: String, paired: Boolean = false): ClipPlayer

/** The picture from [player], filling [modifier]'s size, flipped left to right when [mirrored]. */
@Composable
expect fun ClipVideoSurface(player: ClipPlayer, mirrored: Boolean, modifier: Modifier = Modifier)

/** False when the phone reports it can't decode two videos at once, or is short of memory. */
expect fun canPlayTwoClips(): Boolean

/**
 * Remembers a function that hands a finished still to the system share sheet and returns null, or a
 * message for the user if it couldn't. This writes an unencrypted copy, so warn the user first.
 */
@Composable
expect fun rememberStillSharer(): suspend (ImageBitmap) -> String?
