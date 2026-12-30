package com.example.badmintonbuddy

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withTimeoutOrNull

/** Plays drill sounds. Every call returns immediately except [prepare] and [refresh]. */
interface DrillSounds {
    /** False where spoken calls don't exist (iOS), so the setting is hidden. */
    val spokenSupported: Boolean

    /** Goes up whenever a set of clips is loaded, so clip lengths shown on screen are read again. */
    val clipsVersion: StateFlow<Int>

    /** Makes the clips of [packs] playable, rendering them if needed. False if that isn't possible. */
    suspend fun prepare(packs: Set<CuePack> = setOf(CuePack.CORE)): Boolean

    /** Like [prepare], but also renders again if the phone's voice or language has changed. */
    suspend fun refresh(packs: Set<CuePack> = setOf(CuePack.CORE)): Boolean

    /** Loads the tick of the split step and the countdown. */
    fun prepareTick()

    /** Length of a loaded clip, or null before it is loaded. */
    fun clipMillis(phrase: CuePhrase): Long?

    /** Starts [phrase] now, cutting off the one before it. False if its clip isn't loaded. */
    fun play(phrase: CuePhrase, left: Float, right: Float, lowerMusic: Boolean): Boolean
    fun beep()
    fun tick()
    fun stop()

    /** Whether drill sounds are going to a Bluetooth device right now. */
    fun playsOverBluetooth(): Boolean = false
}

expect object PlatformDrillSounds : DrillSounds

/** Turns drill events into sounds according to the user's settings, falling back to beeps. */
class DrillCues internal constructor(
    private val sounds: DrillSounds,
    private val settings: () -> DrillCueSettings,
    private val audioEnabled: () -> Boolean
) {
    /** Whether this drill is using spoken calls; decided by [begin] so a drill never mixes styles. */
    private var spoken = false

    private val _notice = MutableStateFlow<String?>(null)
    /** Set at most once per app run, when spoken calls couldn't be prepared. */
    val notice: StateFlow<String?> = _notice.asStateFlow()
    private var failureReported = false

    fun dismissNotice() { _notice.value = null }

    private fun reportFailureOnce() {
        if (failureReported) return
        failureReported = true
        _notice.value = "Spoken calls couldn't be prepared, so drills will beep instead. " +
            "Check that an English text-to-speech voice is installed in the phone's settings."
    }

    /** Gets clips ready ahead of a drill, picking up a changed voice. */
    suspend fun preload() {
        if (!audioEnabled()) return
        sounds.prepareTick()
        if (settings().cueStyle.spoken && !sounds.refresh(CuePhrases.packsFor(settings()))) reportFailureOnce()
    }

    /** Call before a set. Returns true if calls will be spoken. */
    suspend fun begin(): Boolean {
        spoken = false
        if (!audioEnabled()) return false
        sounds.prepareTick()
        if (!settings().cueStyle.spoken) return false
        spoken = withTimeoutOrNull(PREPARE_TIMEOUT_MILLIS) { sounds.prepare() } ?: false
        if (!spoken) reportFailureOnce()
        // Shot and forehand/backhand calls are extras: without them the drill still calls plain corners.
        val packs = CuePhrases.packsFor(settings())
        if (spoken && packs.size > 1) withTimeoutOrNull(EXTRA_PACKS_TIMEOUT_MILLIS) { sounds.prepare(packs) }
        return spoken
    }

    /** The best call whose clip is loaded, or null when this drill only beeps. */
    private fun phrase(direction: CourtDirection, shot: ShotType?): CuePhrase? =
        if (spoken) CuePhrases.calls(direction, shot, settings()).firstOrNull { sounds.clipMillis(it) != null } else null

    /** Clip length for a call in this drill; 0 when it only beeps. */
    fun callMillis(direction: CourtDirection, shot: ShotType? = null): Long =
        phrase(direction, shot)?.let(sounds::clipMillis) ?: 0L

    fun call(direction: CourtDirection, shot: ShotType? = null) {
        if (!audioEnabled()) return
        val options = settings()
        // A group shares one speaker, where a single-sided call could be lost.
        val pan = options.earPanning && !options.groupMode
        val left = if (pan && direction.col == 1) 0f else 1f
        val right = if (pan && direction.col == 0) 0f else 1f
        val phrase = phrase(direction, shot)
        if (phrase == null || !sounds.play(phrase, left, right, options.lowerMusic)) sounds.beep()
    }

    /** Speaks [phrase] and returns its length. Without spoken calls it beeps if [beep] and returns 0. */
    fun announce(phrase: CuePhrase, beep: Boolean): Long {
        if (!audioEnabled()) return 0L
        if (spoken && sounds.play(phrase, 1f, 1f, settings().lowerMusic)) return sounds.clipMillis(phrase) ?: 0L
        if (beep) sounds.beep()
        return 0L
    }

    fun tick() {
        if (audioEnabled()) sounds.tick()
    }

    /**
     * One second of the countdown to the first call. Said aloud with corner names, and a tick otherwise: when
     * corners are called by number, "Three, two, one" would sound like corners.
     */
    fun countDown(secondsLeft: Int) {
        if (!audioEnabled() || secondsLeft > DrillTiming.COUNTED_ALOUD_SECONDS) return
        val number = if (spoken && settings().cueStyle == CueStyle.CORNER_NAMES) CuePhrases.countdown(secondsLeft) else null
        if (number == null || !sounds.play(number, 1f, 1f, settings().lowerMusic)) sounds.tick()
    }

    fun stop() = sounds.stop()

    /** True when this drill's sounds reach the player over Bluetooth, so nobody knows when they are heard. */
    fun delayedByBluetooth(): Boolean = audioEnabled() && sounds.playsOverBluetooth()

    companion object {
        /** The first render can take a few seconds; after this the drill starts with beeps. */
        const val PREPARE_TIMEOUT_MILLIS = 12_000L
        /** Extra wait for shot or forehand/backhand clips that weren't ready ahead of the drill. */
        const val EXTRA_PACKS_TIMEOUT_MILLIS = 6_000L
    }
}

/**
 * Setup warning when a selected corner's call is too long for the pace, or null when all fit (or the
 * clips aren't loaded yet).
 */
internal fun callPaceWarning(
    config: DrillConfig,
    settings: DrillCueSettings,
    clipMillis: (CuePhrase) -> Long?
): String? {
    val longest = possibleCalls(config, settings.callShots)
        .mapNotNull { (corner, shot) -> CuePhrases.calls(corner, shot, settings).firstNotNullOfOrNull(clipMillis) }
        .maxOrNull() ?: return null
    val fake = DrillTiming.longestFakeMillis(config)
    val interval = DrillTiming.movementIntervalMillis(config.intervalSeconds, false, 0f, 0L)
    if (DrillTiming.callFits(longest, interval, fake)) return null
    val pace = formatIntervalSeconds(DrillTiming.fastestPaceSeconds(longest, fake).toDouble())
    val because = if (fake != null) " with fake cues on" else ""
    val advice = if (settings.cueStyle == CueStyle.CORNER_NAMES) "Try Numbers, or slow" else "Slow"
    return "Calls will be cut off at this pace$because. $advice the pace to $pace s or more."
}

/** Every corner and shot [config] can call. */
private fun possibleCalls(config: DrillConfig, callShots: Boolean): List<Pair<CourtDirection, ShotType?>> = when {
    config.pattern != null -> config.pattern.steps.map { it.corner to it.shot.takeIf { callShots } }
    callShots -> config.selectedDirections.flatMap { corner -> ShotType.forCorner(corner).map { corner to it } }
    else -> config.selectedDirections.map { it to null }
}.distinct()
