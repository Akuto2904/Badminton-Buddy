package com.example.badmintonbuddy

import kotlin.math.abs

// The words of training plans, kept apart from the screens so they can be tested.

/** "2.2 s". */
internal fun paceText(tenths: Int): String = "${formatTenths(tenths)} s"

/** "About 24 min with warm-up and cool-down". */
internal fun sessionLengthText(seconds: Int): String = "About ${(seconds + 30) / 60} min with warm-up and cool-down"

/** "3 sets of 12, 2.2 s apart, random timing, fake calls". */
internal fun planDrillText(drill: DrillConfig): String = listOfNotNull(
    "${drill.totalSets} sets of ${drill.targetReps}",
    "${formatIntervalSeconds(drill.intervalSeconds.toDouble())} s apart",
    "random timing".takeIf { drill.movementVarianceEnabled },
    "fake calls".takeIf { drill.fakesActive },
    "extra calls to your slowest corners".takeIf { drill.smart }
).joinToString(", ")

/** "Mon, Wed, Fri". */
internal fun weekdaysText(weekdays: Set<Int>): String = weekdays.sorted().joinToString { WeeklyGoal.DAY_NAMES[it].take(3) }

/** "18:00". */
internal fun timeOfDayText(minuteOfDay: Int): String =
    "${(minuteOfDay / 60).toString().padStart(2, '0')}:${(minuteOfDay % 60).toString().padStart(2, '0')}"

/** "Mon, Wed, Fri. Reminder at 18:00". */
internal fun scheduleText(plan: PlanEnrollment): String =
    weekdaysText(plan.weekdays) + (plan.reminderMinute?.let { ". Reminder at ${timeOfDayText(it)}" } ?: ". No reminder")

/** "today", "tomorrow" or "on Thursday": [day] is within a week of [today]. */
internal fun sessionDayText(day: Long, today: Long): String = when (day - today) {
    0L -> "today"
    1L -> "tomorrow"
    else -> "on ${WeeklyGoal.DAY_NAMES[PlanSchedule.weekday(day)]}"
}

/** The sessions of the whole plan for the chosen days, and how many of them are behind the player. */
internal fun planPosition(plan: PlanEnrollment): Pair<Int, Int> {
    val total = plan.plan.weeks.size * plan.days
    return (plan.state.week * plan.days + plan.state.session).coerceAtMost(total) to total
}

/** "Beginner footwork, 3 of 12 sessions done". */
internal fun planProgressText(plan: PlanEnrollment): String =
    planPosition(plan).let { (done, total) -> "${plan.plan.title}, $done of $total sessions done" }

/** "Repeat this week" and the like, or null when there is nothing to repeat yet. */
internal fun repeatWeekLabel(plan: PlanEnrollment): String? = when (PlanProgress.weekToRepeat(plan.state)) {
    null -> null
    plan.state.week -> "Repeat this week"
    else -> "Repeat last week"
}

/** What a session means for the pace of the next one. Null while that depends on how the player says it felt. */
internal fun paceChangeText(plan: TrainingPlan, log: PlanSessionLog): String? {
    val change = PlanProgress.change(log.keepUp, log.feel, log.completed).paceTenths
    if (log.feel == null && change == 0) return null
    val real = (log.paceTenths + change).coerceIn(plan.paceTenths) - log.paceTenths
    return when {
        real < 0 -> "The next session is ${paceText(-real)} faster."
        real > 0 -> "The next session is ${paceText(real)} slower."
        change < 0 -> "You're at this plan's fastest pace."
        change > 0 -> "This is already the plan's gentlest pace."
        log.feel == SessionFeel.TOO_EASY -> "Your speed dropped a little, so the pace stays the same."
        else -> "The pace stays the same."
    }
}

/** What happens to this session itself. Null when nothing changes, when it doesn't come round again, or before the answer. */
internal fun stepChangeText(plan: TrainingPlan, log: PlanSessionLog): String? {
    val change = PlanProgress.change(log.keepUp, log.feel, log.completed).step
    val real = (log.step + change).coerceIn(PlanRules.STEPS) - log.step
    return when {
        !log.completed -> "This session comes up again" + if (real < 0) ", a little easier." else "."
        log.feel == null || log.week >= plan.weeks.lastIndex || real == 0 -> null
        real > 0 -> "Next week this session asks a little more."
        else -> "Next week this session is a little easier."
    }
}

/** The figures of a finished plan, value to caption. Leaves out what wasn't measured at both ends. */
internal fun planSummaryFigures(summary: PlanSummary): List<Pair<String, String>> = listOfNotNull(
    "${summary.sessionsCompleted}" to if (summary.sessionsCompleted == 1) "Session" else "Sessions",
    (if (summary.paceFromTenths == summary.paceToTenths) paceText(summary.paceToTenths)
    else "${formatTenths(summary.paceFromTenths)} to ${paceText(summary.paceToTenths)}") to "Between calls",
    summary.speedChangeMs?.let { change ->
        val tenths = (change * 10).let { if (it < 0) it - 0.5f else it + 0.5f }.toInt()
        "${sign(tenths)}${formatTenths(abs(tenths))} m/s" to "Average speed"
    },
    summary.reactionChangeMs?.let { "${sign(it)}${abs(it)} ms" to "Reaction time" }
)

private fun sign(change: Int): String = if (change > 0) "+" else if (change < 0) "−" else ""

/** Why the plan after a finished one is suggested. */
internal fun suggestionText(finished: TrainingPlan, suggested: TrainingPlan): String {
    val next = TrainingPlans.nextLevel(finished)
    return when {
        suggested.id != finished.id -> "You reached this plan's fastest pace, so ${suggested.title} is next."
        next == null -> "This is the top plan. Do it again to keep your pace, or push the pace yourself."
        else -> "Do it once more to bring your pace down, or move up to ${next.title} if it already feels comfortable."
    }
}
