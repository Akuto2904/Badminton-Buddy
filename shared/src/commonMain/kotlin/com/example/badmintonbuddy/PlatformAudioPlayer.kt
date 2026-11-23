package com.example.badmintonbuddy

/**
 * Platform-specific audio player used by the footwork drill engine.
 *
 * Each target (Android, iOS) provides an `actual` implementation.
 * - **Android:** Uses [android.media.ToneGenerator] for low-latency beeps.
 * - **iOS:** Placeholder for AVFoundation-based playback.
 */
expect object PlatformAudioPlayer {
    /**
     * Plays a short audio cue.
     *
     * @param fileName Logical sound name (e.g. "beep.mp3").
     *                 Actual playback may ignore the file name and use a
     *                 system tone on platforms that don't bundle assets.
     */
    fun playSound(fileName: String)
}
