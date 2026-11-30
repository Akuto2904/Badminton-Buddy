package com.example.badmintonbuddy

import kotlin.random.Random

/**
 * Small, deterministic pieces of the drill engine. Keeping these rules pure lets common tests
 * exercise the same limits and transitions used by the live ViewModel.
 */
internal object DrillRules {
    /** Target share of true cues sent to a focus corner. */
    const val FOCUS_SHARE = 0.4f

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

    fun beginRest(session: DrillSessionState, restSeconds: Int): DrillSessionState =
        session.copy(
            isResting = true,
            restTimeRemaining = restSeconds.coerceAtLeast(0),
            currentDirection = null,
            isFakeActive = false,
        )

    fun beginNextSet(session: DrillSessionState, config: DrillConfig): DrillSessionState =
        session.copy(
            isResting = false,
            currentSet = (session.currentSet + 1).coerceAtMost(config.totalSets.coerceAtLeast(1)),
            currentSetReps = 0,
            timeRemainingSeconds = config.targetDurationSeconds.coerceAtLeast(1)
        )
}

internal object DrillTiming {
    const val MIN_MOVEMENT_VARIANCE_SECONDS = 0.05f
    const val MAX_MOVEMENT_VARIANCE_SECONDS = 0.5f
    const val MIN_FAKE_VARIANCE_MILLIS = 50L
    const val MAX_FAKE_VARIANCE_MILLIS = 500L

    fun clampMovementVarianceSeconds(seconds: Float): Float =
        seconds.coerceIn(MIN_MOVEMENT_VARIANCE_SECONDS, MAX_MOVEMENT_VARIANCE_SECONDS)

    fun clampFakeVarianceMillis(millis: Long): Long =
        millis.coerceIn(MIN_FAKE_VARIANCE_MILLIS, MAX_FAKE_VARIANCE_MILLIS)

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
