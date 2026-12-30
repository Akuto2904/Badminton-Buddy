package com.example.badmintonbuddy

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.SystemClock
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Accelerometer feed for footwork drills.
 * Pulses come from the raw accelerometer. Speed uses the fused TYPE_LINEAR_ACCELERATION sensor (gravity
 * removed with the gyroscope) when available, otherwise the raw accelerometer through a [GravityFilter].
 */
actual object MovementSensor {
    private val detector = MovementPulseDetector()
    private val speedEstimator = MovementSpeedEstimator()
    private val gravityFilter = GravityFilter()
    private var listener: SensorEventListener? = null
    private const val MAX_CLOCK_DIFFERENCE_MILLIS = 1_000L

    private val sensorManager: SensorManager?
        get() = AndroidAppContext.applicationContext
            ?.getSystemService(Context.SENSOR_SERVICE) as? SensorManager

    actual val isAvailable: Boolean
        get() = sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) != null

    actual fun clockMillis(): Long = SystemClock.elapsedRealtime()

    actual fun start(onPulse: () -> Unit, onSpeed: (Float) -> Unit, onMotion: (Float, Long) -> Unit) {
        stop()
        val manager = sensorManager ?: return
        val accelerometer = manager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) ?: return
        val linear = manager.getDefaultSensor(Sensor.TYPE_LINEAR_ACCELERATION)
        detector.reset()
        speedEstimator.reset()
        gravityFilter.reset()

        val newListener = object : SensorEventListener {
            /** Sensor times should already be on [clockMillis]'s clock, but some phones use another one. */
            private var clockOffset: Long? = null

            private fun onLinear(x: Float, y: Float, z: Float, millis: Long) {
                onSpeed(speedEstimator.onSample(x, y, z, millis))
                val offset = clockOffset ?: (clockMillis() - millis)
                    .let { if (abs(it) > MAX_CLOCK_DIFFERENCE_MILLIS) it else 0L }
                    .also { clockOffset = it }
                onMotion(sqrt(x * x + y * y + z * z), millis + offset)
            }

            override fun onSensorChanged(event: SensorEvent) {
                val x = event.values[0]
                val y = event.values[1]
                val z = event.values[2]
                val millis = event.timestamp / 1_000_000L
                when (event.sensor.type) {
                    Sensor.TYPE_ACCELEROMETER -> {
                        if (detector.onSample(x, y, z, millis)) onPulse()
                        if (linear == null) {
                            val (lx, ly, lz) = gravityFilter.linear(x, y, z, millis)
                            onLinear(lx, ly, lz, millis)
                        }
                    }
                    Sensor.TYPE_LINEAR_ACCELERATION -> onLinear(x, y, z, millis)
                }
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }
        // Default handler = main looper, so callbacks can update Compose state directly.
        val registered = runCatching {
            manager.registerListener(newListener, accelerometer, SensorManager.SENSOR_DELAY_GAME)
        }.getOrDefault(false)
        if (!registered) return
        if (linear != null) {
            runCatching { manager.registerListener(newListener, linear, SensorManager.SENSOR_DELAY_GAME) }
        }
        listener = newListener
    }

    actual fun stop() {
        val current = listener ?: return
        listener = null
        runCatching { sensorManager?.unregisterListener(current) }
    }
}
