package com.example.badmintonbuddy

/** The match Today offers to continue. */
internal class UnfinishedMatch(
    /** "Dillon v Sam". */
    val players: String,
    /** "Games 1–0 • 8–5 in this game". */
    val score: String,
    /** The record to load first, or null when the match is still on the scoreboard. */
    val saved: SavedMatch?
) {
    companion object {
        /** A saved match is offered for this many days; after that it was probably left on purpose. */
        const val OFFERED_DAYS = 7
        private const val DAY_MILLIS = 24 * 60 * 60 * 1_000L

        /**
         * The match on the scoreboard if one is under way, or else the last one saved if it wasn't finished.
         * A match is saved from its first completed game on, so an earlier one is only on the scoreboard.
         */
        fun of(onScoreboard: MatchScore, names: PlayerNames, saved: List<SavedMatch>, nowMillis: Long): UnfinishedMatch? {
            if (onScoreboard.underWay) return UnfinishedMatch(players(names, onScoreboard.config.matchType), scoreText(onScoreboard), saved = null)
            val last = saved.maxByOrNull { it.updatedAtMillis }
                ?.takeIf { !it.completed && nowMillis - it.updatedAtMillis <= OFFERED_DAYS * DAY_MILLIS }
                ?: return null
            return UnfinishedMatch(players(last.names, last.config.matchType), scoreText(last.toMatchScore()), last)
        }

        private fun players(names: PlayerNames, type: MatchType) = "${names.team(Side.A, type)} v ${names.team(Side.B, type)}"

        private fun scoreText(score: MatchScore): String = listOfNotNull(
            "Games ${score.setsA}–${score.setsB}".takeIf { score.finishedSets.isNotEmpty() },
            "${score.pointsA}–${score.pointsB} in this game".takeIf { score.pointsA + score.pointsB > 0 }
        ).joinToString(" • ")
    }
}
