package com.example.badmintonbuddy

import kotlin.math.sqrt

/**
 * Optional accelerometer feed for footwork drills.
 *
 * Purely additive: drills, timers and audio cues never depend on it. Platforms or devices without
 * an accelerometer (iOS for now, emulators, host tests) report [isAvailable] = false and
 * [start] becomes a no-op.
 */
expect object MovementSensor {
    /** True if this device can deliver accelerometer data. */
    val isAvailable: Boolean

    /**
     * Starts listening. On the main thread, [onPulse] fires for each detected movement burst and
     * [onSpeed] receives the current estimated movement speed in m/s for every sample. [onMotion]
     * receives the strength of the linear acceleration (gravity removed, m/s²) and when it was measured,
     * on the clock of [clockMillis].
     */
    fun start(onPulse: () -> Unit, onSpeed: (Float) -> Unit, onMotion: (Float, Long) -> Unit)

    /** Now, on the same clock as the times given to `onMotion`. */
    fun clockMillis(): Long

    /** Stops listening. Safe to call repeatedly. */
    fun stop()
}

/**
 * Turns raw accelerometer samples into discrete "movement pulses" (a lunge, push-off or step).
 *
 * Gravity is tracked with a low-pass filter on the vector magnitude, so phone orientation does not
 * matter. A pulse fires when the dynamic acceleration crosses [thresholdMs2], then re-arms only after
 * it settles below half the threshold and [minIntervalMillis] has elapsed (debounce).
 */
class MovementPulseDetector(
    private val thresholdMs2: Float = 2.5f,
    private val minIntervalMillis: Long = 300L,
    private val gravityAlpha: Float = 0.1f,
) {
    private var gravity = Float.NaN
    private var armed = true
    private var lastPulseMillis = Long.MIN_VALUE / 2

    /** Feeds one sample (m/s²). Returns true if this sample completes a new pulse. */
    fun onSample(x: Float, y: Float, z: Float, timestampMillis: Long): Boolean {
        val magnitude = sqrt(x * x + y * y + z * z)
        if (gravity.isNaN()) {
            gravity = magnitude
            return false
        }
        val dynamic = kotlin.math.abs(magnitude - gravity)
        gravity += gravityAlpha * (magnitude - gravity)

        if (!armed) {
            if (dynamic < thresholdMs2 / 2f) armed = true
            return false
        }
        if (dynamic >= thresholdMs2 && timestampMillis - lastPulseMillis >= minIntervalMillis) {
            armed = false
            lastPulseMillis = timestampMillis
            return true
        }
        return false
    }

    fun reset() {
        gravity = Float.NaN
        armed = true
        lastPulseMillis = Long.MIN_VALUE / 2
    }
}
