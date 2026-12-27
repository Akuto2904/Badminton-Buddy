package com.example.badmintonbuddy

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** iOS stub: no spoken calls, tick or music ducking yet. Cues go through [PlatformAudioPlayer]. */
actual object PlatformDrillSounds : DrillSounds {
    override val spokenSupported: Boolean = false
    override val clipsVersion: StateFlow<Int> = MutableStateFlow(0)
    override suspend fun prepare(packs: Set<CuePack>): Boolean = false
    override suspend fun refresh(packs: Set<CuePack>): Boolean = false
    override fun prepareTick() = Unit
    override fun clipMillis(phrase: CuePhrase): Long? = null
    override fun play(phrase: CuePhrase, left: Float, right: Float, lowerMusic: Boolean): Boolean = false
    override fun beep() = PlatformAudioPlayer.playSound("beep.mp3")
    override fun tick() = Unit
    override fun stop() = Unit
}

/** iOS stub: drills run only while the app is open. */
actual object PlatformDrillBackground : DrillBackground {
    override val unavailableMessage: String? =
        "Spoken calls and drills with the screen off are available on Android only. " +
            "On iPhone, keep the app open during a drill."
    override fun running() = Unit
    override fun paused() = Unit
    override fun ended() = Unit
}
