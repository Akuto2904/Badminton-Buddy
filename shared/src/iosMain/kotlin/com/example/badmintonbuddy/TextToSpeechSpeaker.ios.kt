package com.example.badmintonbuddy

/**
 * iOS fallback: read-aloud isn't implemented yet, so [isSupported] is false and the Read Aloud
 * button is hidden. An AVSpeechSynthesizer-backed implementation can replace this later.
 */
actual class TextToSpeechSpeaker actual constructor() : SpeechEngine {
    override val isSupported: Boolean = false
    override fun speak(chunks: List<String>, onFinished: () -> Unit) = onFinished()
    override fun stop() = Unit
    override fun shutdown() = Unit
}
