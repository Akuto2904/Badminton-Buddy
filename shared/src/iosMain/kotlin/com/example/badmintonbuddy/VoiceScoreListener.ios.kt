package com.example.badmintonbuddy

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember

private const val IOS_VOICE_UNAVAILABLE = "Voice scoring is available on Android"

/** iOS fallback: speech recognition isn't implemented yet; the Scorekeeping screen explains this instead. */
actual class VoiceScoreListener actual constructor(
    private val callbacks: VoiceListenerCallbacks
) : VoiceInput {
    override val unavailableReason: String? = IOS_VOICE_UNAVAILABLE
    override fun start(continuous: Boolean) = callbacks.onStopped(IOS_VOICE_UNAVAILABLE)
    override fun stop() = Unit
    override fun destroy() = Unit
}

@Composable
actual fun rememberMicPermission(): MicPermission = remember {
    MicPermission(isGranted = { false }, request = { onResult -> onResult(false) }, openSettings = null)
}
