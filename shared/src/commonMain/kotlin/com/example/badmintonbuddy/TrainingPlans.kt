package com.example.badmintonbuddy

import kotlin.math.roundToInt
import kotlin.math.roundToLong

/** How hard one block is at one of its session's four steps. */
data class PlanDose(
    /** Calls in a set. */
    val reps: Int,
    /** A random extra wait before each call, up to this long. 0 = steady. */
    val varianceSeconds: Float = 0f,
    val fakes: Boolean = false
)

/** One drill of a session: random [corners], or a [pattern]. */
data class PlanBlock(
    val title: String,
    val corners: Set<CourtDirection>,
    val pattern: DrillPattern? = null,
    val smart: Boolean = false,
    /** One for each step, easiest first. */
    val doses: List<PlanDose>
)

data class PlanSession(val title: String, val blocks: List<PlanBlock>)

/** Every week has the same sessions. How hard they are depends on the player (see [PlanProgress]), not the week. */
data class PlanWeek(val sessions: List<PlanSession>)

/**
 * A plan that ships with the app. It lives in code, so an update can correct it. Keep the ids stable, and
 * raise [version] when the sessions change.
 */
data class TrainingPlan(
    val id: String,
    val version: Int,
    val level: String,
    val weeks: List<PlanWeek>,
    /** Seconds between calls, in tenths: where the plan starts, and the limits it adapts within. */
    val startPaceTenths: Int,
    val slowestPaceTenths: Int,
    val fastestPaceTenths: Int,
    val sets: Int,
    val restSeconds: Int,
    val blockRestSeconds: Int
) {
    val title: String get() = "$level footwork"
    val paceTenths: IntRange get() = fastestPaceTenths..slowestPaceTenths

    /** The sessions of [week] for someone who trains [days] days a week: the most important ones come first. */
    fun sessions(week: Int, days: Int): List<PlanSession> = weeks[week].sessions.take(days)

    /** The drill for [block] at [step] (0 to 3). */
    fun drill(block: PlanBlock, step: Int, paceTenths: Int): DrillConfig {
        val dose = block.doses[step]
        return DrillConfig(
            goalMode = DrillGoalMode.REPS,
            targetReps = dose.reps,
            totalSets = sets,
            // The fake takes the start of the move, so without this the real one would get less than the pace.
            intervalSeconds = (paceTenths + if (dose.fakes) PlanRules.FAKE_TENTHS else 0) / 10f,
            selectedDirections = block.corners,
            movementVarianceEnabled = dose.varianceSeconds > 0f,
            movementVarianceSeconds = if (dose.varianceSeconds > 0f) dose.varianceSeconds else DrillConfig().movementVarianceSeconds,
            fakeCuesEnabled = dose.fakes,
            fakeDurationMs = PlanRules.FAKE_TENTHS * 100L,
            smart = block.smart,
            pattern = block.pattern,
            restSeconds = restSeconds
        )
    }

    /** The whole session with its rests, the warm-up and the cool-down. */
    fun sessionSeconds(session: PlanSession, step: Int, paceTenths: Int): Int {
        val drills = session.blocks.sumOf { block ->
            val config = drill(block, step, paceTenths)
            // Random timing adds half its limit on average.
            val extra = if (config.movementVarianceEnabled) config.movementVarianceSeconds / 2 else 0f
            (DrillTiming.plannedSeconds(config) ?: 0L) + (extra * config.targetReps * config.totalSets).roundToLong()
        }
        return drills.toInt() + (session.blocks.size - 1) * blockRestSeconds + WarmUpRoutines.all.sumOf { it.totalSeconds }
    }

    /** [earned], or an easier step when a slow pace would make the session too long. */
    fun stepFor(session: PlanSession, earned: Int, paceTenths: Int): Int =
        (earned.coerceIn(PlanRules.STEPS) downTo 0).firstOrNull {
            sessionSeconds(session, it, paceTenths) <= PlanRules.MAX_SESSION_SECONDS
        } ?: 0
}

/** The limits plans adapt by. The percentages are starting values that haven't been tuned on real drills yet. */
object PlanRules {
    val STEPS = 0..3
    val DAYS = 2..4
    const val MAX_SESSION_SECONDS = 30 * 60
    /** Length of a fake, and the time added to the pace of a block that has them. */
    const val FAKE_TENTHS = 3

    /** Speed against the player's usual speed, and what it does to the next session. The first two need "Too easy" as well. */
    const val MUCH_FASTER_FROM = 1.10
    const val FASTER_FROM = 0.95
    const val SAME_FROM = 0.85
    const val SLOWER_FROM = 0.70
    /** Below this the phone probably isn't on the player, so the session isn't judged. */
    const val MEASURED_FROM = 0.30
    /** Fewer judged calls than this say too little about a session. */
    const val MIN_JUDGED_CALLS = 20
    /** Measured moves to a corner before the player has a usual speed there. */
    const val MIN_USUAL_MOVES = 5
    /** How many earlier drills the usual speed is taken from. */
    const val USUAL_DRILLS = 10
}

/** The three plans. */
object TrainingPlans {
    private fun pattern(id: String) = BuiltInPatterns.ALL.first { it.id == "builtin-$id" }

    private val FRONT = setOf(CourtDirection.FRONT_LEFT, CourtDirection.FRONT_RIGHT)
    private val MIDDLE = setOf(CourtDirection.MIDDLE_LEFT, CourtDirection.MIDDLE_RIGHT)
    private val BACK = setOf(CourtDirection.BACK_LEFT, CourtDirection.BACK_RIGHT)

    /** Extra wait at each step, and the steps that have fakes. */
    private class Extras(val variance: List<Float> = List(4) { 0f }, val fakes: Set<Int> = emptySet())

    private fun set(id: String, vararg reps: Int): PlanBlock =
        pattern(id).let { PlanBlock(it.name, it.corners, it, doses = reps.map { r -> PlanDose(r) }) }

    private fun random(title: String, corners: Set<CourtDirection>, extras: Extras, vararg reps: Int, smart: Boolean = false) =
        PlanBlock(title, corners, smart = smart, doses = reps.mapIndexed { step, r -> PlanDose(r, extras.variance[step], step in extras.fakes) })

    private const val FRONT_BACK = "Front and back corners"
    private const val ALL_SIX = "All six corners"

    val BEGINNER: TrainingPlan = Extras().let { steady ->
        TrainingPlan(
            id = "beginner", version = 1, level = "Beginner",
            startPaceTenths = 30, slowestPaceTenths = 36, fastestPaceTenths = 24,
            sets = 3, restSeconds = 30, blockRestSeconds = 60,
            weeks = fourWeeks(
                PlanSession("Front and back", listOf(
                    random("Front corners", FRONT, steady, 8, 10, 12, 14),
                    random("Back corners", BACK, steady, 8, 10, 12, 14),
                    set("front-back-straight", 16, 16, 16, 16)
                )),
                PlanSession("Round the court", listOf(
                    set("four-corners-clockwise", 12, 12, 16, 16),
                    set("four-corners-anticlockwise", 12, 12, 12, 16),
                    random(ALL_SIX, CourtDirection.ALL, steady, 10, 14, 14, 16)
                )),
                PlanSession("Side to side", listOf(
                    set("side-to-side-defence", 12, 12, 16, 16),
                    random("Middle and front corners", FRONT + MIDDLE, steady, 10, 12, 12, 16),
                    random(ALL_SIX, CourtDirection.ALL, steady, 10, 14, 14, 16)
                )),
                PlanSession("Corner to corner", listOf(
                    random(FRONT_BACK, FRONT + BACK, steady, 10, 12, 14, 16),
                    set("diagonal-x", 12, 12, 12, 16),
                    random(ALL_SIX, CourtDirection.ALL, steady, 10, 14, 16, 16)
                ))
            )
        )
    }

    val INTERMEDIATE: TrainingPlan = run {
        val variance = listOf(0f, 0.2f, 0.2f, 0.3f)
        val varied = Extras(variance)
        val withFakes = Extras(variance, fakes = setOf(2, 3))
        TrainingPlan(
            id = "intermediate", version = 1, level = "Intermediate",
            startPaceTenths = 22, slowestPaceTenths = 26, fastestPaceTenths = 17,
            sets = 3, restSeconds = 30, blockRestSeconds = 60,
            weeks = fourWeeks(
                PlanSession("Front–back speed", listOf(
                    set("front-back-straight", 16, 16, 24, 24),
                    random(FRONT_BACK, FRONT + BACK, varied, 16, 20, 22, 24),
                    set("front-back-diagonal", 16, 16, 16, 24),
                    random(ALL_SIX, CourtDirection.ALL, withFakes, 16, 20, 22, 24)
                )),
                PlanSession("Round the court", listOf(
                    set("four-corners-clockwise", 16, 16, 20, 24),
                    set("four-corners-anticlockwise", 16, 16, 20, 24),
                    random(FRONT_BACK, FRONT + BACK, varied, 16, 20, 22, 24),
                    random(ALL_SIX, CourtDirection.ALL, withFakes, 16, 20, 22, 24)
                )),
                PlanSession("Defence and sides", listOf(
                    set("side-to-side-defence", 16, 16, 20, 24),
                    random("Middle and back corners", MIDDLE + BACK, varied, 16, 18, 21, 24),
                    random("Middle and front corners", FRONT + MIDDLE, varied, 16, 18, 21, 24),
                    random(ALL_SIX, CourtDirection.ALL, withFakes, 16, 20, 22, 24)
                )),
                PlanSession("Attack", listOf(
                    set("smash-rush-net", 16, 16, 20, 24),
                    set("clear-drop-net", 18, 18, 18, 24),
                    random(FRONT_BACK, FRONT + BACK, varied, 14, 18, 22, 24),
                    random(ALL_SIX, CourtDirection.ALL, withFakes, 16, 20, 24, 24, smart = true)
                ))
            )
        )
    }

    val ADVANCED: TrainingPlan = run {
        val variance = listOf(0.2f, 0.2f, 0.3f, 0.3f)
        val fakesLast = Extras(variance, fakes = setOf(3))
        val fakesFromThree = Extras(variance, fakes = setOf(2, 3))
        val fakesFromTwo = Extras(variance, fakes = setOf(1, 2, 3))
        TrainingPlan(
            id = "advanced", version = 1, level = "Advanced",
            startPaceTenths = 18, slowestPaceTenths = 22, fastestPaceTenths = 13,
            sets = 4, restSeconds = 20, blockRestSeconds = 45,
            weeks = fourWeeks(
                PlanSession("Front–back power", listOf(
                    set("front-back-diagonal", 16, 16, 24, 24),
                    random(FRONT_BACK, FRONT + BACK, fakesFromThree, 20, 22, 22, 24),
                    set("smash-rush-net", 16, 20, 20, 24),
                    random(ALL_SIX, CourtDirection.ALL, fakesFromTwo, 20, 22, 22, 24)
                )),
                PlanSession("Full-court speed", listOf(
                    set("diagonal-x", 16, 20, 20, 24),
                    set("clear-drop-net", 18, 18, 24, 24),
                    random(FRONT_BACK, FRONT + BACK, fakesFromThree, 18, 20, 22, 24),
                    random(ALL_SIX, CourtDirection.ALL, fakesFromTwo, 20, 22, 22, 24)
                )),
                PlanSession("Defence to attack", listOf(
                    set("side-to-side-defence", 16, 20, 20, 24),
                    set("smash-rush-net", 16, 20, 20, 24),
                    random("Middle and back corners", MIDDLE + BACK, fakesFromThree, 20, 20, 24, 24),
                    random(ALL_SIX, CourtDirection.ALL, fakesFromTwo, 20, 20, 24, 24)
                )),
                PlanSession("Match pressure", listOf(
                    random("Middle and front corners", FRONT + MIDDLE, fakesLast, 18, 20, 22, 24),
                    random("Middle and back corners", MIDDLE + BACK, fakesLast, 18, 20, 22, 24),
                    random(FRONT_BACK, FRONT + BACK, fakesFromThree, 18, 20, 22, 24),
                    random(ALL_SIX, CourtDirection.ALL, fakesFromTwo, 18, 20, 22, 24, smart = true)
                ))
            )
        )
    }

    /** Easiest first. */
    val ALL: List<TrainingPlan> = listOf(BEGINNER, INTERMEDIATE, ADVANCED)

    fun byId(id: String): TrainingPlan? = ALL.firstOrNull { it.id == id }

    fun nextLevel(plan: TrainingPlan): TrainingPlan? = ALL.getOrNull(ALL.indexOfFirst { it.id == plan.id } + 1)

    private fun fourWeeks(vararg sessions: PlanSession) = List(4) { PlanWeek(sessions.toList()) }
}

/** The calls to one corner that say how well the player kept up: those that didn't follow a fake. */
data class JudgedCalls(
    val calls: Int,
    /** How many of them the player moved for. */
    val moved: Int,
    /** Average speed over all [calls], with 0 m/s for those they didn't move for. */
    val averageMs: Double
)

/** How a session went against the player's own usual speed. 1.0 = as fast as usual. */
data class KeepUp(val calls: Int, val ratio: Double) {
    /** The ratio in words. No percentage: early on there is no usual speed yet, only moves made and missed. */
    val text: String
        get() = when {
            ratio >= PlanRules.MUCH_FASTER_FROM -> "Faster than your usual speed"
            ratio >= PlanRules.FASTER_FROM -> "You kept up well"
            ratio >= PlanRules.SAME_FROM -> "You kept up with most of it"
            ratio >= PlanRules.SLOWER_FROM -> "That pace was a stretch"
            else -> "That pace was too fast for now"
        }

    companion object {
        /**
         * Compares each block's calls with the [usual] speed to the same corners. At a corner without a usual
         * speed yet, a move counts as 1 and a missed call as 0. Null when there is too little to go by.
         */
        fun of(blocks: List<Map<CourtDirection, JudgedCalls>>, usual: Map<CourtDirection, CornerSpeed>): KeepUp? {
            var calls = 0
            var total = 0.0
            for ((corner, judged) in blocks.flatMap { it.entries }) {
                if (judged.calls <= 0) continue
                val normal = usual[corner]?.takeIf { it.cues >= PlanRules.MIN_USUAL_MOVES && it.averageMs > 0.0 }
                calls += judged.calls
                total += if (normal != null) judged.calls * judged.averageMs / normal.averageMs else judged.moved.toDouble()
            }
            if (calls < PlanRules.MIN_JUDGED_CALLS) return null
            return KeepUp(calls, total / calls).takeIf { it.ratio >= PlanRules.MEASURED_FROM }
        }

        /** The same for the drills of a session. A drill without a single move wasn't measured. */
        fun ofDrills(drills: List<FinishedDrill>, usual: Map<CourtDirection, CornerSpeed>): KeepUp? =
            of(drills.mapNotNull { it.extras.speed?.takeIf(MovementSpeedSummary::hasData)?.judged }, usual)
    }
}

/** The player's own word, asked for after every session. */
enum class SessionFeel(val label: String) { TOO_EASY("Too easy"), ABOUT_RIGHT("About right"), TOO_HARD("Too hard") }

/** Where a player is in a plan, and how hard it is for them now. */
data class PlanState(
    /** 0 to 3; equal to the number of weeks once the plan is finished. */
    val week: Int,
    /** The next session of that week, from 0. */
    val session: Int,
    val paceTenths: Int,
    /** The step (0 to 3) each session has earned, by its place in the week. */
    val steps: List<Int>
) {
    fun isFinished(plan: TrainingPlan): Boolean = week >= plan.weeks.size

    companion object {
        fun start(plan: TrainingPlan) =
            PlanState(0, 0, plan.startPaceTenths, List(plan.weeks.maxOf { it.sessions.size }) { 0 })
    }
}

/** What a session changes: the pace of the next one, and how hard this one is when it comes round again. */
data class PlanChange(val paceTenths: Int, val step: Int)

/** Moves a player through a plan. Nothing gets harder because time has passed, only because of how a session went. */
object PlanProgress {
    /**
     * The speed alone never makes a plan faster: someone at their usual speed every time would be pushed to the
     * fastest pace within weeks. It takes the player's word that it was too easy, and speed that held up.
     * Without an answer ([feel] is null) the pace can only stay or get slower.
     */
    fun change(keepUp: KeepUp?, feel: SessionFeel?, completed: Boolean): PlanChange {
        val ratio = keepUp?.ratio
        val slower = when {
            ratio == null || ratio >= PlanRules.SAME_FROM -> 0
            ratio >= PlanRules.SLOWER_FROM -> 1
            else -> 2
        }
        val pace = when (feel) {
            SessionFeel.TOO_EASY -> when {
                ratio == null -> -1
                ratio >= PlanRules.MUCH_FASTER_FROM -> -2
                ratio >= PlanRules.FASTER_FROM -> -1
                else -> slower
            }
            SessionFeel.TOO_HARD -> maxOf(slower, 1)
            SessionFeel.ABOUT_RIGHT, null -> slower
        }
        val step = when {
            !completed -> -1
            feel == SessionFeel.TOO_HARD -> if (ratio != null && ratio < PlanRules.SLOWER_FROM) -1 else 0
            ratio != null -> if (ratio >= PlanRules.SAME_FROM) 1 else if (ratio < PlanRules.SLOWER_FROM) -1 else 0
            feel == SessionFeel.TOO_EASY || feel == SessionFeel.ABOUT_RIGHT -> 1
            else -> 0
        }
        return PlanChange(pace, step)
    }

    /**
     * [state] with [change] applied to the session at [session]. [playedStep] is the step it was played at,
     * which can be below the one it had earned: a step up is always from what the player really did.
     */
    fun adapt(plan: TrainingPlan, state: PlanState, session: Int, playedStep: Int, change: PlanChange): PlanState = state.copy(
        paceTenths = (state.paceTenths + change.paceTenths).coerceIn(plan.paceTenths),
        steps = state.steps.mapIndexed { i, step -> if (i == session) (playedStep + change.step).coerceIn(PlanRules.STEPS) else step }
    )

    /** The session after this one, for a player who trains [days] days a week. */
    fun advance(state: PlanState, days: Int): PlanState =
        if (state.session + 1 < days) state.copy(session = state.session + 1) else state.copy(week = state.week + 1, session = 0)

    /** After changing the number of days: a session that no longer exists is skipped. */
    fun withDays(state: PlanState, days: Int): PlanState =
        if (state.session < days) state else state.copy(week = state.week + 1, session = 0)

    /**
     * The week [repeatWeek] goes back to: this one, or the one just finished when this one hasn't been started
     * (also when the plan is over). Null before the plan's first session, where there is nothing to repeat.
     */
    fun weekToRepeat(state: PlanState): Int? = if (state.session > 0) state.week else (state.week - 1).takeIf { it >= 0 }

    /** Back to the first session of [weekToRepeat]. Pace and steps stay. */
    fun repeatWeek(state: PlanState): PlanState = weekToRepeat(state)?.let { state.copy(week = it, session = 0) } ?: state
}

/** "Week 2 · Session 1 of 3". */
fun planPlaceText(state: PlanState, days: Int): String = "Week ${state.week + 1} · Session ${state.session + 1} of $days"

/** "Week 2 · Session 1 of 3: Front–back speed". Null once the plan is finished. */
fun planPositionText(plan: TrainingPlan, state: PlanState, days: Int): String? {
    if (state.isFinished(plan)) return null
    val session = plan.sessions(state.week, days).getOrNull(state.session) ?: return null
    return "${planPlaceText(state, days)}: ${session.title}"
}

/** What a finished plan achieved. Speeds and reaction times are null unless both ends of the plan have them. */
data class PlanSummary(
    val sessionsCompleted: Int,
    val paceFromTenths: Int,
    val paceToTenths: Int,
    val speedChangeMs: Float?,
    val reactionChangeMs: Int?,
    /** The plan to do next: the level above for a player at this one's fastest pace, otherwise this one again. */
    val suggested: TrainingPlan
) {
    companion object {
        /** Compares the first [ENDS] completed sessions with the last [ENDS]. [drills] are found by the time they finished. */
        private const val ENDS = 2

        fun of(plan: TrainingPlan, state: PlanState, logs: List<PlanSessionLog>, drills: List<TrainingSessionDetail>): PlanSummary {
            val done = logs.filter { it.completed }.sortedBy { it.finishedAtMillis }
            val byTime = drills.associateBy { it.completedAtMillis }
            fun of(sessions: List<PlanSessionLog>) = sessions.flatMap { it.drillTimes }.mapNotNull(byTime::get)
            // Sessions that count for both ends would compare the player with themselves.
            val comparable = done.size >= 2 * ENDS
            val first = if (comparable) of(done.take(ENDS)) else emptyList()
            val last = if (comparable) of(done.takeLast(ENDS)) else emptyList()
            return PlanSummary(
                sessionsCompleted = done.size,
                paceFromTenths = done.firstOrNull()?.paceTenths ?: plan.startPaceTenths,
                paceToTenths = state.paceTenths,
                // The sessions at each end train different corners, so only those in both are compared.
                speedChangeMs = LikeForLike.change(first, last)?.let { it.after - it.before },
                reactionChangeMs = reactionChange(first, last)?.roundToInt(),
                suggested = TrainingPlans.nextLevel(plan)?.takeIf { state.paceTenths <= plan.fastestPaceTenths } ?: plan
            )
        }

        /** Difference between two averages, each weighted by how many reactions are behind it. */
        private fun reactionChange(first: List<TrainingSessionDetail>, last: List<TrainingSessionDetail>): Float? {
            fun average(drills: List<TrainingSessionDetail>): Float? {
                val values = drills.mapNotNull { drill -> drill.reactions?.let { r -> r.medianMs?.let { it.toFloat() to r.valid } } }
                    .filter { it.second > 0 }
                return if (values.isEmpty()) null else values.sumOf { it.first.toDouble() * it.second }.toFloat() / values.sumOf { it.second }
            }
            return (average(last) ?: return null) - (average(first) ?: return null)
        }
    }
}
