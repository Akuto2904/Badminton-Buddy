package com.example.badmintonbuddy

import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/** Playback speeds offered for reviewing a clip, slowest first. */
enum class ClipSpeed(val factor: Float, val label: String, val spoken: String) {
    TENTH(0.1f, "0.1×", "one tenth speed"),
    QUARTER(0.25f, "0.25×", "quarter speed"),
    HALF(0.5f, "0.5×", "half speed"),
    NORMAL(1f, "1×", "normal speed")
}

/**
 * Frame-time maths for stepping and scrubbing. Times are in microseconds, the unit video timestamps use;
 * the player seeks in whole milliseconds and then shows the first frame at or after that point, so every
 * seek here is worked out to land just before the frame it wants.
 */
object FrameTiming {
    const val FALLBACK_FPS = 30f
    private const val MAX_FPS = 480f

    /** The clip's frame rate, or 30 when the file doesn't give a usable one. */
    fun cleanFrameRate(reported: Float?): Float =
        reported?.takeIf { it.isFinite() && it >= 1f && it <= MAX_FPS } ?: FALLBACK_FPS

    fun frameDurationUs(fps: Float): Long = (1_000_000.0 / cleanFrameRate(fps)).roundToLong()

    /** 1-based number of the frame at [frameUs]; approximate for phone clips with a varying frame rate. */
    fun frameNumber(frameUs: Long, fps: Float): Long =
        (frameUs.coerceAtLeast(0).toDouble() / frameDurationUs(fps)).roundToLong() + 1

    /** Whether two timestamps belong to the same frame (closer than half a frame). */
    fun sameFrame(aUs: Long, bUs: Long, frameDurationUs: Long): Boolean = abs(aUs - bUs) * 2 < frameDurationUs

    /** Seek that shows the frame nearest [targetUs]. */
    fun seekMsNearest(targetUs: Long, frameDurationUs: Long): Long =
        (targetUs - frameDurationUs / 2).coerceAtLeast(0) / 1000

    /** Seek that shows the frame after the one at [frameUs]; [exact] when that is a real frame timestamp. */
    fun nextFrameSeekMs(frameUs: Long, frameDurationUs: Long, exact: Boolean = true): Long =
        // From a real timestamp, the first frame after it is the next one, however long the gap.
        if (exact) frameUs.coerceAtLeast(0) / 1000 + 1
        else seekMsNearest(frameUs + frameDurationUs, frameDurationUs)

    /** Seek that shows the frame before the one at [frameUs]. */
    fun previousFrameSeekMs(frameUs: Long, frameDurationUs: Long): Long =
        seekMsNearest(frameUs - frameDurationUs, frameDurationUs)

    /** The latest seek that still lands on a frame; seeking to the very end shows nothing new. */
    fun lastFrameSeekMs(durationUs: Long, frameDurationUs: Long): Long =
        seekMsNearest(durationUs - frameDurationUs, frameDurationUs)

    /** Whole frames moved by a drag of [dragPx] on the fine-scrub strip. */
    fun framesForDrag(dragPx: Float, pxPerFrame: Float): Int =
        if (pxPerFrame <= 0f) 0 else (dragPx / pxPerFrame).toInt()

    /** "0:01.233"; minutes, seconds and milliseconds. */
    fun formatTime(us: Long): String {
        val totalMs = us.coerceAtLeast(0) / 1000
        val seconds = totalMs / 1000 % 60
        val ms = totalMs % 1000
        return "${totalMs / 60_000}:${seconds.toString().padStart(2, '0')}.${ms.toString().padStart(3, '0')}"
    }

    /** "1.2 seconds", for TalkBack. */
    fun spokenTime(us: Long): String {
        val tenths = (us.coerceAtLeast(0) / 100_000.0).roundToInt()
        val minutes = tenths / 600
        val rest = "${tenths % 600 / 10}.${tenths % 10} seconds"
        return when (minutes) {
            0 -> rest
            1 -> "1 minute $rest"
            else -> "$minutes minutes $rest"
        }
    }

    /**
     * Whether playback is too heavy for the phone: more than a quarter of the frames due in [elapsedMs]
     * were dropped.
     */
    fun isStruggling(droppedFrames: Int, elapsedMs: Long, fps: Float, speed: Float): Boolean {
        val due = elapsedMs / 1000.0 * cleanFrameRate(fps) * speed
        return due >= 1 && droppedFrames / due > 0.25
    }
}

/**
 * Turns "one frame back/forward" taps into seeks. Quick taps count even if the frame from the last tap
 * isn't on screen yet: until it is, steps are worked out from where that tap was heading.
 */
class FrameStepper(var frameDurationUs: Long = FrameTiming.frameDurationUs(FrameTiming.FALLBACK_FPS)) {
    /** Timestamp of the frame on screen. */
    var frameUs: Long = 0
        private set
    private var headingUs: Long? = null

    /** The player has put the frame at [ptsUs] on screen. */
    fun onFrame(ptsUs: Long) {
        frameUs = ptsUs
        if (headingUs?.let { FrameTiming.sameFrame(it, ptsUs, frameDurationUs) } == true) headingUs = null
    }

    /** The player has finished every seek it was asked for, so the frame on screen is the right base again. */
    fun onSettled() {
        headingUs = null
    }

    /** A jump that isn't a step (scrubbing, loop, a saved drawing). */
    fun onSeek(targetUs: Long) {
        headingUs = targetUs.coerceAtLeast(0)
    }

    /** Position in ms to seek to for one step [forward] or back. */
    fun step(forward: Boolean, durationUs: Long): Long {
        val base = headingUs ?: frameUs
        val seekMs = if (forward) {
            minOf(
                FrameTiming.nextFrameSeekMs(base, frameDurationUs, exact = headingUs == null),
                // Never go past the last frame, but always allow the exact "next frame" from a real one.
                maxOf(FrameTiming.lastFrameSeekMs(durationUs, frameDurationUs), frameUs / 1000 + 1)
            )
        } else {
            FrameTiming.previousFrameSeekMs(base, frameDurationUs)
        }
        val target = if (forward) base + frameDurationUs else base - frameDurationUs
        headingUs = target.coerceIn(0, (durationUs - frameDurationUs).coerceAtLeast(0))
        return seekMs
    }
}

/** An A–B loop. Both ends are frame timestamps; it repeats once both are set. */
data class LoopRange(val aUs: Long? = null, val bUs: Long? = null) {
    val isActive: Boolean get() = aUs != null && bUs != null

    /** Sets the start. A start at or after the end clears the end, so the loop is never backwards. */
    fun withStart(us: Long): LoopRange = LoopRange(us, bUs?.takeIf { it > us })

    /** Sets the end. An end before the start swaps them; on the same frame it is ignored. */
    fun withEnd(us: Long): LoopRange = when {
        aUs == null || us > aUs -> copy(bUs = us)
        us < aUs -> LoopRange(us, aUs)
        else -> this
    }

    /** Where to jump when playback is at [positionUs], or null to carry on. */
    fun restartFrom(positionUs: Long, ended: Boolean = false): Long? =
        if (isActive && (ended || positionUs >= bUs!!)) aUs else null
}

/**
 * Two clips lined up on a sync point each (e.g. the moment of the hit). The shared timeline is 0 at the
 * hit, negative before it, and covers only the part both clips have.
 */
data class SyncPlan(
    val firstSyncUs: Long,
    val secondSyncUs: Long,
    val firstDurationUs: Long,
    val secondDurationUs: Long
) {
    val startUs: Long = -minOf(firstSyncUs, secondSyncUs)
    val endUs: Long = minOf(firstDurationUs - firstSyncUs, secondDurationUs - secondSyncUs).coerceAtLeast(startUs)
    val lengthUs: Long get() = endUs - startUs

    fun clamp(timelineUs: Long): Long = timelineUs.coerceIn(startUs, endUs)
    fun firstAt(timelineUs: Long): Long = firstSyncUs + clamp(timelineUs)
    fun secondAt(timelineUs: Long): Long = secondSyncUs + clamp(timelineUs)
    fun timelineOfFirst(positionUs: Long): Long = positionUs - firstSyncUs
    fun timelineOfSecond(positionUs: Long): Long = positionUs - secondSyncUs

    /** How far the second clip is ahead of the first (negative when behind). */
    fun driftUs(firstPositionUs: Long, secondPositionUs: Long): Long =
        timelineOfSecond(secondPositionUs) - timelineOfFirst(firstPositionUs)
}

/** What to do about the second clip running ahead of or behind the first. */
sealed interface DriftFix {
    /** Play the second clip at [speed]: the chosen speed, or slightly off it until the clips line up. */
    data class PlayAt(val speed: Float) : DriftFix
    /** Too far apart to nudge back unnoticed: line both clips up again. */
    data object Realign : DriftFix
}

/** Keeps two compared clips together by nudging the second one's speed. */
object DriftRules {
    private const val MAX_NUDGE = 0.1f

    /** Largest gap, in clip time, that a nudge can close within about three seconds. */
    fun realignThresholdUs(speed: Float): Long = (3_000_000L * speed * MAX_NUDGE).toLong()

    /**
     * Drift under half a frame can't be seen, so the second clip just plays at [speed]. Beyond that its
     * speed changes by up to 10% to close the gap in about a second, and beyond
     * [realignThresholdUs] both clips are lined up again.
     */
    fun fix(driftUs: Long, speed: Float, frameDurationUs: Long): DriftFix {
        val gap = abs(driftUs)
        if (gap * 2 <= frameDurationUs) return DriftFix.PlayAt(speed)
        if (gap > maxOf(realignThresholdUs(speed), frameDurationUs)) return DriftFix.Realign
        val nudge = (-driftUs / 1_000_000f / speed).coerceIn(-MAX_NUDGE, MAX_NUDGE)
        return DriftFix.PlayAt(speed * (1 + nudge))
    }
}
