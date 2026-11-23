package com.example.badmintonbuddy

/**
 * iOS implementation of [PlatformAudioPlayer].
 *
 * Currently a stub. A production implementation would use
 * AVFoundation's `AVAudioPlayer` or `AudioServicesPlaySystemSound`
 * to play short beep cues during footwork drills.
 */
actual object PlatformAudioPlayer {
    /**
     * Plays a short audio cue.
     *
     * @param fileName Logical sound name (e.g. "beep.mp3").
     *                 Not yet implemented on iOS.
     */
    actual fun playSound(fileName: String) {
        // Per-account footwork audio-cue setting.
        if (!SettingsRepository.audioEnabled.value) return
        // TODO: Implement using AVFoundation for iOS audio playback.
    }
}
