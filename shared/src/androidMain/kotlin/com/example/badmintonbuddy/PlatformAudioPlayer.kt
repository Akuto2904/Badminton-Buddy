package com.example.badmintonbuddy

import android.media.AudioManager
import android.media.ToneGenerator

/**
 * Android implementation of [PlatformAudioPlayer].
 *
 * Uses [ToneGenerator] to produce a short, low-latency beep suitable
 * for real-time footwork drill cues on court. No audio file assets are
 * required — the system's built-in tone is used instead.
 */
actual object PlatformAudioPlayer {
    /** Shared tone generator at max volume on the music stream. */
    private val toneGenerator = ToneGenerator(AudioManager.STREAM_MUSIC, 100)

    /**
     * Plays a short 150 ms high-pitched beep.
     *
     * @param fileName Ignored on Android; a system tone is used instead.
     */
    actual fun playSound(fileName: String) {
        // Per-account footwork audio-cue setting.
        if (!SettingsRepository.audioEnabled.value) return
        toneGenerator.startTone(ToneGenerator.TONE_PROP_BEEP, 150)
    }
}
