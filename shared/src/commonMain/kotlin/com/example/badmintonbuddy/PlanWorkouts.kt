package com.example.badmintonbuddy

/** A plan session that was played, with the plan it belongs to. */
data class PlayedPlanSession(val plan: TrainingPlan, val log: PlanSessionLog) {
    private val session: PlanSession? get() = plan.weeks.getOrNull(log.week)?.sessions?.getOrNull(log.session)

    /** "Round the court". */
    val title: String get() = session?.title ?: "Session ${log.session + 1}"

    /** "Beginner footwork, week 2, session 1". */
    val place: String get() = "${plan.title}, week ${log.week + 1}, session ${log.session + 1}"

    fun drillTitle(index: Int): String = session?.blocks?.getOrNull(index)?.title ?: "Drill ${index + 1}"
}

/**
 * A plan session as the history shows it: one workout, though each of its drills has a row of its own. Drills
 * are found by the time they finished, because a restored backup gives the rows new ids.
 */
data class PlanWorkout(
    val played: PlayedPlanSession,
    /** The drills still in the history, in the order they were played. Never empty. */
    val drills: List<TrainingSessionDetail>
) {
    val reps: Int get() = drills.sumOf { it.totalReps }
    val activeSeconds: Long get() = drills.sumOf { it.activeSeconds ?: 0L }
    val topSpeedMs: Float? get() = drills.mapNotNull { it.topSpeedMs }.maxOrNull()

    /** Over every measured move of the session. */
    val averageSpeedMs: Float?
        get() {
            val measured = drills.filter { it.averageSpeedMs != null && it.measuredMoves > 0 }
            val moves = measured.sumOf { it.measuredMoves }
            return if (moves == 0) null else (measured.sumOf { it.averageSpeedMs!!.toDouble() * it.measuredMoves } / moves).toFloat()
        }

    /** What [drill] trained, such as "Back corners". */
    fun titleOf(drill: TrainingSessionDetail): String = played.drillTitle(played.log.drillTimes.indexOf(drill.completedAtMillis))
}

object PlanWorkouts {
    /** [session] with its drills out of [drills], or null when none are left. */
    fun of(session: PlayedPlanSession, drills: List<TrainingSessionDetail>): PlanWorkout? =
        of(session, drills.associateBy { it.completedAtMillis })

    private fun of(session: PlayedPlanSession, byTime: Map<Long, TrainingSessionDetail>): PlanWorkout? =
        session.log.drillTimes.mapNotNull(byTime::get).takeIf { it.isNotEmpty() }?.let { PlanWorkout(session, it) }

    /** The history newest first, with the drills of each plan session as one entry. */
    fun group(drills: List<TrainingSessionDetail>, sessions: List<PlayedPlanSession>): List<RecentActivity> {
        val byTime = drills.associateBy { it.completedAtMillis }
        val workouts = sessions.mapNotNull { of(it, byTime) }
        val inPlans = workouts.flatMap { it.drills }.map { it.id }.toSet()
        return (drills.filter { it.id !in inPlans }.map(RecentActivity::Drill) + workouts.map(RecentActivity::Plan))
            .sortedByDescending { it.timestampMillis }
    }

    /** How many workouts the drills that finished at [drillTimes] make up: those of one plan session count once. */
    fun count(drillTimes: List<Long>, sessions: List<PlanSessionLog>): Int {
        val sessionOf = sessions.flatMap { log -> log.drillTimes.map { it to log.id } }.toMap()
        val (planned, single) = drillTimes.partition { it in sessionOf }
        return single.size + planned.map(sessionOf::getValue).distinct().size
    }
}
