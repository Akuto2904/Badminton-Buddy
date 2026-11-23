package com.example.badmintonbuddy

/**
 * Small, deterministic pieces of the drill engine. Keeping these rules pure lets common tests
 * exercise the same limits and transitions used by the live ViewModel.
 */
internal object DrillRules {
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
