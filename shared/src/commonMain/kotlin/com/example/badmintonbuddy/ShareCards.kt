package com.example.badmintonbuddy

/** One labelled figure on a result card. */
data class ShareRow(val label: String, val value: String)

/** What a result card says. The image and the text that goes with it are both made from this. */
data class ShareCard(
    /** "Footwork drill", "Footwork session" or "Badminton match". */
    val title: String,
    val date: String,
    /** The biggest line: "40 reps" or "2–1". */
    val headline: String,
    /** Under the headline: "2 sets" or "Sam won". */
    val subhead: String,
    val rows: List<ShareRow>
) {
    /** The card in words, for apps that don't show the image and for screen readers. */
    fun text(): String = buildList {
        add("$title, $date")
        add("$headline, $subhead")
        rows.forEach { add("${it.label}: ${it.value}") }
        add("Shared from $SHARE_APP_NAME")
    }.joinToString("\n")
}

const val SHARE_APP_NAME = "Badminton Buddy"

/** What a shared result card says, for a drill, a training plan session or a match. [ShareCardImage] draws it. */
object ShareCards {
    /** [playerName] is only given when "Include my name" is ticked. */
    fun drill(session: TrainingSessionDetail, streakDays: Int, playerName: String?, tz: UtcOffsetAt): ShareCard = ShareCard(
        title = "Footwork drill",
        date = date(session.completedAtMillis, tz),
        headline = counted(session.totalReps, "rep"),
        subhead = counted(session.totalSets, "set"),
        rows = listOfNotNull(
            player(playerName),
            ShareRow("Corners", corners(session)),
            session.topSpeedMs?.let { ShareRow("Top speed", "${formatSpeed(it)} (est.)") },
            session.reactions?.medianMs?.let { ShareRow("Reaction time", "${formatReaction(it)} (est.)") },
            streak(streakDays)
        )
    )

    /** One card for a whole training plan session. */
    fun planWorkout(workout: PlanWorkout, streakDays: Int, playerName: String?, tz: UtcOffsetAt): ShareCard = ShareCard(
        title = "Footwork session",
        date = date(workout.played.log.finishedAtMillis, tz),
        headline = counted(workout.reps, "rep"),
        subhead = counted(workout.drills.size, "drill"),
        rows = listOfNotNull(
            player(playerName),
            ShareRow("Session", workout.played.title),
            ShareRow("Plan", workout.played.plan.title),
            workout.topSpeedMs?.let { ShareRow("Top speed", "${formatSpeed(it)} (est.)") },
            streak(streakDays)
        )
    )

    private fun player(name: String?) = name?.trim()?.takeIf { it.isNotEmpty() }?.let { ShareRow("Player", it) }

    private fun streak(days: Int) = days.takeIf { it > 0 }?.let { ShareRow("Streak", counted(it, "day")) }

    /** Without [includeNames] the sides are "Player 1"/"Player 2", or "Team A"/"Team B" in doubles. */
    fun match(
        config: ScoreConfig,
        games: List<FinishedSet>,
        winner: Side?,
        names: PlayerNames,
        playedAtMillis: Long,
        includeNames: Boolean,
        tz: UtcOffsetAt
    ): ShareCard {
        fun label(side: Side) = sideLabel(side, config.matchType, names, includeNames)
        val wonA = games.count { it.winner == Side.A }
        val wonB = games.size - wonA
        return ShareCard(
            title = "Badminton match",
            date = date(playedAtMillis, tz),
            headline = "$wonA–$wonB",
            subhead = winner?.let { "${label(it)} won" } ?: "Level on games",
            rows = listOf(ShareRow("Sides", "${label(Side.A)} v ${label(Side.B)}")) +
                games.mapIndexed { index, game -> ShareRow("Game ${index + 1}", "${game.pointsA}–${game.pointsB}") } +
                ShareRow("Format", "${config.matchType.label}, ${config.formatSummary()}")
        )
    }

    /** Consecutive active days up to the day of the workout, so an old card shows the streak it had then. */
    fun streakOn(workoutMillis: Long, activityMillis: List<Long>, tz: UtcOffsetAt): Int {
        val day = LocalDays.epochDay(workoutMillis, tz)
        val days = activityMillis.map { LocalDays.epochDay(it, tz) }.filter { it <= day }.toSet()
        return ProgressStats.currentStreak(days, day)
    }

    /** True when at least one side has a name typed in; otherwise there is nothing to include. */
    fun hasNames(names: PlayerNames, type: MatchType): Boolean =
        if (type == MatchType.SINGLES) listOf(0, 2).any { names.entries[it].isNotBlank() }
        else names.entries.any { it.isNotBlank() }

    private fun sideLabel(side: Side, type: MatchType, names: PlayerNames, includeNames: Boolean): String {
        if (!includeNames) return PlayerNames().short(side, type)
        if (type == MatchType.SINGLES) return names.player(side, 0, type)
        val pair = if (side == Side.A) names.entries.take(2) else names.entries.drop(2)
        if (pair.all { it.isBlank() }) return names.short(side, type)
        return "${names.player(side, 0, type)} & ${names.player(side, 1, type)}"
    }

    private fun corners(session: TrainingSessionDetail): String = when {
        session.directions.size == CourtDirection.entries.size -> "All ${CourtDirection.entries.size}"
        session.directions.isEmpty() -> "${session.zonesCount}"
        else -> session.directions.joinToString(", ") { it.displayName }
    }

    private fun date(millis: Long, tz: UtcOffsetAt): String {
        val day = LocalDays.epochDay(millis, tz)
        return LocalDays.fullDate(day)
    }

}
