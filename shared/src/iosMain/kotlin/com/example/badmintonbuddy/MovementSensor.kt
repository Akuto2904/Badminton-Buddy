package com.example.badmintonbuddy

/** iOS fallback: no accelerometer integration yet, so drills run exactly as before. */
actual object MovementSensor {
    actual val isAvailable: Boolean = false
    actual fun start(onPulse: () -> Unit, onSpeed: (Float) -> Unit) = Unit
    actual fun stop() = Unit
}
