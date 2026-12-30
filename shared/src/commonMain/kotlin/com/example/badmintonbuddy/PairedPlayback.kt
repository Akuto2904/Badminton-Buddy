package com.example.badmintonbuddy

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlin.math.abs

/**
 * Plays two clips over the shared timeline of a [SyncPlan], where 0 is the sync point.
 * [tick] must be called about once per screen refresh while [playing].
 */
@Stable
interface ComparePlayback {
    val plan: SyncPlan
    val playing: Boolean
    val timelineUs: Long
    /** Clip time moved by one frame step. */
    val stepUs: Long
    /** Start again at the end, rather than stopping. */
    var repeat: Boolean

    fun changeSpeed(speed: Float)
    fun play()
    fun pause()
    fun seekTo(timelineUs: Long)
    fun step(forward: Boolean)
    fun beginScrub()
    fun endScrub()
    fun tick()
}

/**
 * Both clips at once, locked together. The first clip leads; the second is nudged to follow it. Both
 * start only once both have their frame ready, and wait for each other if one stalls.
 */
class PairedPlayback(
    private val first: ClipPlayer,
    private val second: ClipPlayer,
    override val plan: SyncPlan
) : ComparePlayback {
    override var playing by mutableStateOf(false)
        private set
    override var timelineUs by mutableLongStateOf(plan.clamp(0))
        private set
    override var repeat = true
    private var speed = 1f

    /** Both clips are paused until each has the right frame on screen. */
    private var holding = false
    private var followerSpeed = 1f

    /** The clips keep losing each other, so this phone isn't managing both at once. */
    var struggling by mutableStateOf(false)
        private set
    private var steadyTicks = 0
    private var quickRealigns = 0

    /** The finer of the two frame rates, so no frame of either clip is skipped. */
    override val stepUs: Long get() = minOf(first.frameDurationUs, second.frameDurationUs)

    override fun changeSpeed(speed: Float) {
        this.speed = speed
        first.setSpeed(speed)
        setFollowerSpeed(speed)
    }

    override fun seekTo(timelineUs: Long) {
        this.timelineUs = plan.clamp(timelineUs)
        hold()
        first.seekTo(plan.firstAt(this.timelineUs))
        second.seekTo(plan.secondAt(this.timelineUs))
    }

    override fun play() {
        if (first.error != null || second.error != null) return
        playing = true
        seekTo(if (timelineUs >= plan.endUs - stepUs) plan.startUs else timelineUs)
    }

    /** Pauses and lines both clips up on the moment the first one stopped at. */
    override fun pause() {
        if (!playing) return
        playing = false
        seekTo(if (holding) timelineUs else plan.timelineOfFirst(first.positionUs()))
    }

    override fun step(forward: Boolean) {
        pause()
        seekTo(timelineUs + if (forward) stepUs else -stepUs)
    }

    override fun beginScrub() {
        pause()
        first.beginScrub()
        second.beginScrub()
    }

    override fun endScrub() {
        first.endScrub()
        second.endScrub()
    }

    override fun tick() {
        if (!playing) return
        if (first.error != null || second.error != null) {
            playing = false
            hold()
            return
        }
        if (holding) {
            if (first.settled && second.settled) {
                holding = false
                setFollowerSpeed(speed)
                first.play()
                second.play()
            }
            return
        }
        steadyTicks++
        val now = plan.timelineOfFirst(first.positionUs())
        timelineUs = plan.clamp(now)
        val finished = now >= plan.endUs || first.ended || second.ended
        when {
            finished && repeat -> seekTo(plan.startUs)
            finished -> {
                playing = false
                hold()
                timelineUs = plan.endUs
            }
            // Paused from outside, e.g. the app went to the background.
            !first.playing || !second.playing -> pause()
            // One clip is still loading: stop the other and carry on together.
            !first.settled || !second.settled -> realign(now)
            else -> when (val fix = DriftRules.fix(plan.driftUs(first.positionUs(), second.positionUs()), speed, second.frameDurationUs)) {
                is DriftFix.PlayAt -> setFollowerSpeed(fix.speed)
                DriftFix.Realign -> realign(now)
            }
        }
    }

    private fun realign(now: Long) {
        quickRealigns = if (steadyTicks < STEADY_TICKS) quickRealigns + 1 else 1
        steadyTicks = 0
        if (quickRealigns >= MAX_QUICK_REALIGNS) struggling = true
        seekTo(now)
    }

    private fun hold() {
        holding = true
        first.pause()
        second.pause()
    }

    private fun setFollowerSpeed(value: Float) {
        // Tiny corrections aren't worth interrupting the player for; the chosen speed itself always is.
        if (value == followerSpeed || (value != speed && abs(value - followerSpeed) < speed * 0.02f)) return
        followerSpeed = value
        second.setSpeed(value)
    }

    private companion object {
        /** About a second of playing together. */
        const val STEADY_TICKS = 60
        const val MAX_QUICK_REALIGNS = 4
    }
}

/**
 * The fallback when two videos can't be decoded together: the same stretch of each clip, one after the
 * other. Only one player exists at a time; the screen creates the one for [showingFirst] and hands it
 * over with [show].
 */
class SequentialPlayback(override val plan: SyncPlan, startWithFirst: Boolean = true) : ComparePlayback {
    override var playing by mutableStateOf(false)
        private set
    override var timelineUs by mutableLongStateOf(plan.clamp(0))
        private set
    override var repeat = true
    var showingFirst by mutableStateOf(startWithFirst)
        private set

    private enum class Stage { LOADING, LINING_UP, RUNNING }
    private var stage = Stage.LOADING
    private var player: ClipPlayer? = null
    private var speed = 1f

    override val stepUs: Long
        get() = player?.frameDurationUs ?: FrameTiming.frameDurationUs(FrameTiming.FALLBACK_FPS)

    private fun clipPosition(timeline: Long) = if (showingFirst) plan.firstAt(timeline) else plan.secondAt(timeline)
    private fun timelineOf(position: Long) =
        if (showingFirst) plan.timelineOfFirst(position) else plan.timelineOfSecond(position)

    /** [next] is now the player for the clip being shown. */
    fun show(next: ClipPlayer) {
        if (player === next) return
        player = next
        stage = Stage.LOADING
        next.setSpeed(speed)
    }

    /** The shown clip has loaded: if paused, show the right frame ([tick] does it while playing). */
    fun onLoaded() {
        if (!playing) seekTo(timelineUs)
    }

    /** Switches to the other clip at the same moment. */
    fun showClip(first: Boolean) {
        if (first == showingFirst) return
        pause()
        showingFirst = first
        player = null
        stage = Stage.LOADING
    }

    override fun changeSpeed(speed: Float) {
        this.speed = speed
        player?.setSpeed(speed)
    }

    override fun seekTo(timelineUs: Long) {
        this.timelineUs = plan.clamp(timelineUs)
        player?.pause()
        player?.seekTo(clipPosition(this.timelineUs))
        stage = Stage.LINING_UP
    }

    override fun play() {
        if (player?.error != null) return
        playing = true
        seekTo(if (timelineUs >= plan.endUs - stepUs) plan.startUs else timelineUs)
    }

    override fun pause() {
        if (!playing) return
        playing = false
        val current = player
        seekTo(if (current == null || stage != Stage.RUNNING) timelineUs else timelineOf(current.positionUs()))
    }

    override fun step(forward: Boolean) {
        pause()
        seekTo(timelineUs + if (forward) stepUs else -stepUs)
    }

    override fun beginScrub() {
        pause()
        player?.beginScrub()
    }

    override fun endScrub() {
        player?.endScrub()
    }

    override fun tick() {
        val current = player ?: return
        if (!playing) return
        if (current.error != null) {
            playing = false
            return
        }
        when (stage) {
            Stage.LOADING -> if (current.ready) seekTo(timelineUs)
            Stage.LINING_UP -> if (current.settled) {
                stage = Stage.RUNNING
                current.play()
            }
            Stage.RUNNING -> {
                val now = timelineOf(current.positionUs())
                timelineUs = plan.clamp(now)
                when {
                    now >= plan.endUs || current.ended -> finishClip(current)
                    !current.playing -> pause()
                }
            }
        }
    }

    private fun finishClip(current: ClipPlayer) {
        current.pause()
        if (!showingFirst && !repeat) {
            playing = false
            timelineUs = plan.endUs
            return
        }
        showingFirst = !showingFirst
        timelineUs = plan.startUs
        player = null
        stage = Stage.LOADING
    }
}
