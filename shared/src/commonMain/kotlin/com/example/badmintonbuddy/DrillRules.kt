package com.example.badmintonbuddy

import kotlin.math.roundToLong
import kotlin.random.Random

/**
 * Small, deterministic pieces of the drill engine. Keeping these rules pure lets common tests
 * exercise the same limits and transitions used by the live ViewModel.
 */
internal object DrillRules {
    /** Target share of true cues sent to a focus corner. */
    const val FOCUS_SHARE = 0.4f

    /** Rest between sets, unless a training plan sets its own ([DrillConfig.restSeconds]). */
    const val REST_SECONDS = 15

    /**
     * Picks the next true cue from [pool], never repeating [previous] when there is a choice.
     *
     * Without a [focus] (or when the focus isn't in the pool) this is the original uniform pick.
     * With one, the focus is chosen often enough that it receives about [focusShare] of all cues and the
     * other corners share the rest evenly. Because the focus can't follow itself, it is chosen with
     * probability p = share / (1 - share) whenever the previous cue was elsewhere, so the long-run share
     * is p / (1 + p) = share. Shares of 50% or more aren't reachable with the no-repeat rule.
     */
    fun nextDirection(
        pool: List<CourtDirection>,
        previous: CourtDirection?,
        focus: CourtDirection?,
        random: Random,
        focusShare: Float = FOCUS_SHARE
    ): CourtDirection? {
        if (pool.isEmpty()) return null
        if (focus == null || focus !in pool || pool.size < 2) {
            var target = pool.random(random)
            while (pool.size > 1 && target == previous) {
                target = pool.random(random)
            }
            return target
        }
        val others = pool.filter { it != focus }
        if (previous == focus) return others.random(random)
        val share = focusShare.coerceIn(0f, 0.499f)
        val focusChance = share / (1f - share)
        if (random.nextFloat() < focusChance) return focus
        val choices = others.filter { it != previous }
        // Only one other corner and it was just used: the focus is the only non-repeating choice.
        return if (choices.isEmpty()) focus else choices.random(random)
    }

    fun repLimitReached(config: DrillConfig, session: DrillSessionState): Boolean =
        (config.goalMode == DrillGoalMode.REPS) &&
            (session.currentSetReps >= config.targetReps.coerceAtLeast(1))

    fun hasMoreSets(config: DrillConfig, session: DrillSessionState): Boolean =
        session.currentSet < config.totalSets.coerceAtLeast(1)

    /** Sets with at least one call so far. A set that is still being counted in isn't one of them. */
    fun setsPlayed(session: DrillSessionState): Int =
        (if (session.currentSetReps > 0) session.currentSet else session.currentSet - 1).coerceAtLeast(1)

    fun beginRest(session: DrillSessionState, restSeconds: Int): DrillSessionState =
        session.copy(
            isResting = true,
            restTimeRemaining = restSeconds.coerceAtLeast(0),
            currentDirection = null,
            currentShot = null,
            isFakeActive = false,
        )

    /** Rest before the next drill of a training plan: like the rest before a set, with no set played yet. */
    fun beginBlockRest(session: DrillSessionState, restSeconds: Int): DrillSessionState =
        beginRest(session, restSeconds).copy(
            isPaused = false,
            countdownSeconds = null,
            currentSet = 0,
            currentSetReps = 0,
            totalCompletedReps = 0,
            movementPulses = 0,
            currentSpeedMs = 0f
        )

    fun beginNextSet(session: DrillSessionState, config: DrillConfig): DrillSessionState =
        session.copy(
            isResting = false,
            currentSet = (session.currentSet + 1).coerceAtMost(config.totalSets.coerceAtLeast(1)),
            currentSetReps = 0,
            timeRemainingSeconds = config.targetDurationSeconds.coerceAtLeast(1)
        )
}

/** Every timing rule of a drill, as pure functions the tests can check. */
internal object DrillTiming {
    const val MIN_MOVEMENT_VARIANCE_SECONDS = 0.05f
    const val MAX_MOVEMENT_VARIANCE_SECONDS = 0.5f
    const val MIN_FAKE_VARIANCE_MILLIS = 50L
    const val MAX_FAKE_VARIANCE_MILLIS = 500L

    /** The time after a true cue that follows a fake never drops below this, so it stays playable. */
    const val MIN_CUE_DELAY_MILLIS = 350L
    /** Pause before the first cue of a set that starts by itself after a rest. */
    const val GET_READY_MILLIS = 800L

    /** From Start to the first call, in seconds: time to pocket the phone and reach base. */
    const val MIN_COUNTDOWN_SECONDS = 3
    const val MAX_COUNTDOWN_SECONDS = 10
    const val DEFAULT_COUNTDOWN_SECONDS = 5
    /** The countdown after a pause or a skipped rest, unless the player's own is shorter. */
    const val RESUME_COUNTDOWN_SECONDS = 3
    /** Longer countdowns are silent until this many seconds are left. */
    const val COUNTED_ALOUD_SECONDS = 5

    const val MIN_SPLIT_STEP_LEAD_MILLIS = 150L
    const val MAX_SPLIT_STEP_LEAD_MILLIS = 400L
    const val DEFAULT_SPLIT_STEP_LEAD_MILLIS = 250L
    /** A tick never sounds closer than this to the cue before it, or it would blur into that cue. */
    const val MIN_TICK_GAP_MILLIS = 100L

    /** Silence wanted between the end of a spoken call and the next one. */
    const val CALL_MARGIN_MILLIS = 150L

    fun clampSplitStepLeadMillis(millis: Long): Long =
        millis.coerceIn(MIN_SPLIT_STEP_LEAD_MILLIS, MAX_SPLIT_STEP_LEAD_MILLIS)

    /** How to spend the time before a cue: wait, then (with a tick) tick and wait [tickLeadMillis] more. */
    data class CueWait(val beforeTickMillis: Long, val tickLeadMillis: Long?) {
        val totalMillis: Long get() = beforeTickMillis + (tickLeadMillis ?: 0L)
    }

    /**
     * Splits the [gapMillis] before a cue around the split-step tick. The total is always exactly
     * [gapMillis], so turning the tick on never changes the pace of a drill. When the gap is too short
     * for the chosen lead, the lead shrinks; if less than the shortest lead would fit, there is no tick.
     */
    fun splitStepWait(gapMillis: Long, tickEnabled: Boolean, leadMillis: Long): CueWait {
        val gap = gapMillis.coerceAtLeast(0L)
        if (!tickEnabled) return CueWait(gap, null)
        val lead = minOf(clampSplitStepLeadMillis(leadMillis), gap - MIN_TICK_GAP_MILLIS)
        if (lead < MIN_SPLIT_STEP_LEAD_MILLIS) return CueWait(gap, null)
        return CueWait(gap - lead, lead)
    }

    /** Time from a true cue to the next cue. [fakeMillis] is the fake just shown, or null without one. */
    fun delayAfterCueMillis(intervalMillis: Long, fakeMillis: Long?): Long =
        if (fakeMillis == null) intervalMillis
        else (intervalMillis - fakeMillis).coerceAtLeast(MIN_CUE_DELAY_MILLIS)

    /** Get-ready pause, long enough for a spoken announcement to finish before the first tick or call. */
    fun getReadyMillis(announcementMillis: Long, tickLeadMillis: Long): Long =
        if (announcementMillis <= 0L) GET_READY_MILLIS
        else maxOf(GET_READY_MILLIS, announcementMillis + CALL_MARGIN_MILLIS + tickLeadMillis)

    /**
     * How long a spoken fake lasts. It is stretched past [fakeMillis] so the fake call can be heard in
     * full, but only as far as the interval leaves room for the true call. Otherwise the true call cuts
     * it off. Never shorter than [fakeMillis]; beeps (clip lengths of 0) are unchanged.
     */
    fun spokenFakeMillis(fakeMillis: Long, fakeClipMillis: Long, trueClipMillis: Long, intervalMillis: Long): Long {
        val room = intervalMillis - maxOf(MIN_CUE_DELAY_MILLIS, trueClipMillis + CALL_MARGIN_MILLIS)
        return maxOf(fakeMillis, minOf(fakeClipMillis, room))
    }

    /** Whether a call of [clipMillis] ends at least 150 ms before the next one, even after the longest fake. */
    fun callFits(clipMillis: Long, intervalMillis: Long, longestFakeMillis: Long?): Boolean =
        clipMillis <= delayAfterCueMillis(intervalMillis, longestFakeMillis) - CALL_MARGIN_MILLIS

    /** The fastest pace, in tenths of a second rounded up, at which [callFits] holds. */
    fun fastestPaceSeconds(clipMillis: Long, longestFakeMillis: Long?): Float {
        val needed = clipMillis + CALL_MARGIN_MILLIS + (longestFakeMillis ?: 0L)
        return ((needed + 99L) / 100L) / 10f
    }

    /** Longest fake [config] can produce, or null with fakes off. */
    fun longestFakeMillis(config: DrillConfig): Long? = if (!config.fakesActive) null else
        fakeCueDurationMillis(config.fakeDurationMs, config.fakeVarianceEnabled, config.fakeVarianceMs, Long.MAX_VALUE)

    fun clampMovementVarianceSeconds(seconds: Float): Float =
        seconds.coerceIn(MIN_MOVEMENT_VARIANCE_SECONDS, MAX_MOVEMENT_VARIANCE_SECONDS)

    fun clampFakeVarianceMillis(millis: Long): Long =
        millis.coerceIn(MIN_FAKE_VARIANCE_MILLIS, MAX_FAKE_VARIANCE_MILLIS)

    /** How long a drill takes with its rests, leaving out random timing; null when it never ends by itself. */
    fun plannedSeconds(config: DrillConfig): Long? {
        val set = when (config.goalMode) {
            DrillGoalMode.REPS -> config.targetReps * config.intervalSeconds
            DrillGoalMode.TIME -> config.targetDurationSeconds.toFloat()
            DrillGoalMode.CONTINUOUS -> return null
        }
        val sets = config.totalSets.coerceAtLeast(1)
        return (set * sets).roundToLong() + config.restSeconds * (sets - 1L)
    }

    fun movementIntervalMillis(
        baseIntervalSeconds: Float,
        varianceEnabled: Boolean,
        maxVarianceSeconds: Float,
        randomAdditionMillis: Long
    ): Long {
        val baseMillis = (baseIntervalSeconds.coerceAtLeast(0f) * 1_000f).toLong()
        if (!varianceEnabled) return baseMillis
        val maxAddition = (clampMovementVarianceSeconds(maxVarianceSeconds) * 1_000f).toLong()
        return baseMillis + randomAdditionMillis.coerceIn(0L, maxAddition)
    }

    fun fakeCueDurationMillis(
        baseDurationMillis: Long,
        varianceEnabled: Boolean,
        maxVarianceMillis: Long,
        randomAdditionMillis: Long
    ): Long {
        val baseMillis = baseDurationMillis.coerceAtLeast(0L)
        if (!varianceEnabled) return baseMillis
        return baseMillis + randomAdditionMillis.coerceIn(
            0L,
            clampFakeVarianceMillis(maxVarianceMillis)
        )
    }
}
