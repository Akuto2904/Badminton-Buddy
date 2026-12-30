package com.example.badmintonbuddy

import kotlin.math.exp
import kotlin.math.sqrt

/**
 * Estimates movement speed (m/s) by integrating gravity-free acceleration.
 *
 * Phone accelerometers drift when integrated, so the estimate is kept honest with:
 * - a leak that decays velocity back toward zero (drift can't build up over a drill),
 * - a zero-velocity reset once the phone has been still for [stillMillis] (between moves),
 * - skipping integration across sensor gaps, and clamping to a plausible human maximum.
 * Results are estimates for comparing moves and directions, not lab-grade measurements.
 */
class MovementSpeedEstimator(
    private val stillThresholdMs2: Float = 0.6f,
    private val stillMillis: Long = 200L,
    private val leakPerSecond: Float = 1.2f,
    private val maxSpeedMs: Float = DEFAULT_MAX_SPEED_MS,
    private val maxGapMillis: Long = 100L,
) {
    private var vx = 0f
    private var vy = 0f
    private var vz = 0f
    private var lastMillis = -1L
    private var stillSinceMillis = -1L

    /** Feeds one linear-acceleration sample (gravity removed, m/s²). Returns the current speed estimate. */
    fun onSample(ax: Float, ay: Float, az: Float, timestampMillis: Long): Float {
        val previous = lastMillis
        lastMillis = timestampMillis
        if (previous < 0) return 0f
        val dtMillis = timestampMillis - previous
        if (dtMillis <= 0 || dtMillis > maxGapMillis) return speed()

        val magnitude = sqrt(ax * ax + ay * ay + az * az)
        if (magnitude < stillThresholdMs2) {
            if (stillSinceMillis < 0) stillSinceMillis = timestampMillis
            if (timestampMillis - stillSinceMillis >= stillMillis) {
                vx = 0f; vy = 0f; vz = 0f
                return 0f
            }
        } else {
            stillSinceMillis = -1L
        }

        val dt = dtMillis / 1000f
        val decay = exp(-leakPerSecond * dt)
        vx = (vx + ax * dt) * decay
        vy = (vy + ay * dt) * decay
        vz = (vz + az * dt) * decay
        val current = speed()
        if (current > maxSpeedMs) {
            val scale = maxSpeedMs / current
            vx *= scale; vy *= scale; vz *= scale
        }
        return speed()
    }

    fun speed(): Float = sqrt(vx * vx + vy * vy + vz * vz)

    companion object {
        /** Upper bound on any speed estimate; above this the reading is treated as sensor error. */
        const val DEFAULT_MAX_SPEED_MS = 20f
    }

    fun reset() {
        vx = 0f; vy = 0f; vz = 0f
        lastMillis = -1L
        stillSinceMillis = -1L
    }
}

/**
 * Removes gravity from raw accelerometer samples (fallback for devices without a fused
 * linear-acceleration sensor) using a time-based low-pass estimate of the gravity vector.
 */
class GravityFilter(private val timeConstantMillis: Float = 800f) {
    private var gx = Float.NaN
    private var gy = 0f
    private var gz = 0f
    private var lastMillis = -1L

    /** Returns the linear (gravity-free) acceleration as a triple. */
    fun linear(x: Float, y: Float, z: Float, timestampMillis: Long): Triple<Float, Float, Float> {
        if (gx.isNaN() || lastMillis < 0) {
            gx = x; gy = y; gz = z
            lastMillis = timestampMillis
            return Triple(0f, 0f, 0f)
        }
        val dt = (timestampMillis - lastMillis).coerceIn(0L, 200L).toFloat()
        lastMillis = timestampMillis
        val alpha = dt / (timeConstantMillis + dt)
        gx += alpha * (x - gx)
        gy += alpha * (y - gy)
        gz += alpha * (z - gz)
        return Triple(x - gx, y - gy, z - gz)
    }

    fun reset() {
        gx = Float.NaN
        lastMillis = -1L
    }
}

/** Estimated speed towards one corner over a drill. */
data class DirectionSpeed(
    val direction: CourtDirection,
    val moves: Int,
    val averageMs: Float,
    val topMs: Float
)

/** Estimated speed over a whole drill, and per corner. */
data class MovementSpeedSummary(
    /** Moves where movement was detected (peak speed at or above the minimum). */
    val moves: Int,
    /** Mean of each move's peak speed. */
    val averageMs: Float,
    val topMs: Float,
    /** One entry per cued direction that had at least one measured move, in court order. */
    val perDirection: List<DirectionSpeed>,
    /** Cues the player didn't move for, by corner. They don't affect the averages above. */
    val still: Map<CourtDirection, Int> = emptyMap(),
    /** Every call that didn't follow a fake, for training plans. Not stored in the history. */
    val judged: Map<CourtDirection, JudgedCalls> = emptyMap()
) {
    val hasData: Boolean get() = moves > 0
}

/**
 * Attributes speed to drill cues: each true cue opens a window, and that window's peak speed is
 * recorded as one move toward the cued direction when the next cue (or rest/end) closes it.
 *
 * Speed left over from the move before isn't credited: only the rise above the lowest speed seen in the
 * window counts, and with [onCue]'s `ignoreUntilMillis` the start of the window is skipped altogether.
 * A move that starts from standing still is recorded at its full peak.
 */
class MovementSpeedTracker(private val minMoveSpeedMs: Float = MIN_MOVE_SPEED_MS) {
    private val peaks = mutableMapOf<CourtDirection, MutableList<Float>>()
    private val still = mutableMapOf<CourtDirection, Int>()
    /** Peaks of the calls that didn't follow a fake, with 0 for those without a move. */
    private val judged = mutableMapOf<CourtDirection, MutableList<Float>>()
    private var windowDirection: CourtDirection? = null
    private var windowAfterFake = false
    private var windowPeak = 0f
    private var windowLowest = 0f
    /** Without a sample there is no telling whether the player moved. */
    private var windowMeasured = false
    private var ignoreUntil = Long.MIN_VALUE
    private var lastSpeed = 0f

    /**
     * A new true cue for [direction]; pass null for fake cues so their movement isn't attributed.
     * Until [ignoreUntilMillis] the player can only be finishing the move before (see [carryOverMillis]).
     * [afterFake] means that a fake took the start of the move.
     */
    fun onCue(direction: CourtDirection?, ignoreUntilMillis: Long = Long.MIN_VALUE, afterFake: Boolean = false) {
        closeWindow()
        windowDirection = direction
        windowAfterFake = afterFake
        windowLowest = lastSpeed
        ignoreUntil = ignoreUntilMillis
    }

    fun onSpeed(speedMs: Float, atMillis: Long = 0L) {
        lastSpeed = speedMs
        if (windowDirection == null) return
        windowMeasured = true
        if (atMillis < ignoreUntil || speedMs < windowLowest) windowLowest = speedMs
        else windowPeak = maxOf(windowPeak, speedMs - windowLowest)
    }

    /**
     * Ends the current window (rest, stop or completion). When it is [cutShort] the player may not have had
     * time to move, so standing still isn't held against them.
     */
    fun closeWindow(cutShort: Boolean = false) {
        val direction = windowDirection
        if (direction != null) {
            val moved = windowPeak >= minMoveSpeedMs
            if (moved) peaks.getOrPut(direction) { mutableListOf() }.add(windowPeak)
            else if (windowMeasured && !cutShort) still[direction] = (still[direction] ?: 0) + 1
            if (!windowAfterFake && (moved || windowMeasured && !cutShort)) {
                judged.getOrPut(direction) { mutableListOf() }.add(if (moved) windowPeak else 0f)
            }
        }
        windowDirection = null
        windowPeak = 0f
        windowMeasured = false
    }

    fun summary(): MovementSpeedSummary {
        val all = peaks.values.flatten()
        return MovementSpeedSummary(
            moves = all.size,
            averageMs = if (all.isEmpty()) 0f else all.sum() / all.size,
            topMs = all.maxOrNull() ?: 0f,
            perDirection = CourtDirection.entries.mapNotNull { direction ->
                val list = peaks[direction]
                if (list.isNullOrEmpty()) null
                else DirectionSpeed(direction, list.size, list.sum() / list.size, list.max())
            },
            still = still.toMap(),
            judged = judged.mapValues { (_, speeds) -> JudgedCalls(speeds.size, speeds.count { it > 0f }, speeds.sum().toDouble() / speeds.size) }
        )
    }

    fun reset() {
        peaks.clear()
        still.clear()
        judged.clear()
        lastSpeed = 0f
        windowDirection = null
        windowPeak = 0f
        windowMeasured = false
    }

    companion object {
        /** A cue window whose peak stays below this is a wait/stationary window, not a move. */
        const val MIN_MOVE_SPEED_MS = 0.3f
        /** Hearing a call and stopping what you were doing takes about this long. */
        const val CARRY_OVER_MILLIS = 500L

        /** How much of the time after a cue to skip when the player was still moving as it came. */
        fun carryOverMillis(nextCueInMillis: Long): Long = minOf(CARRY_OVER_MILLIS, nextCueInMillis / 2)
    }
}

/** "2.4 m/s" with one decimal, without platform-specific formatting. */
fun formatSpeed(speedMs: Float): String {
    val tenths = (speedMs * 10f + 0.5f).toInt().coerceAtLeast(0)
    return "${formatTenths(tenths)} m/s"
}
