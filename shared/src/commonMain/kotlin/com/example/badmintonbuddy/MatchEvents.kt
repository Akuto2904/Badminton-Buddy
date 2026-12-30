package com.example.badmintonbuddy

/** A moment in a match the players should be told about. */
sealed interface MatchEvent {
    /** Short phrase spoken when voice scoring's spoken confirmations are on; null = nothing extra to say. */
    val announcement: String?

    /** The leading score reached the interval point: a [seconds]-long break, once per game. */
    data class MidGameInterval(val seconds: Int = INTERVAL_SECONDS) : MatchEvent {
        override val announcement get() = "Interval"
    }

    /** The players swap ends: after each game, or [midGame] in the deciding game at the interval point. */
    data class ChangeEnds(val midGame: Boolean) : MatchEvent {
        override val announcement get() = "Change ends"
    }

    /** A game finished and another follows: a [seconds]-long break. */
    data class GameBreak(val seconds: Int = GAME_BREAK_SECONDS) : MatchEvent {
        override val announcement get() = "Two minute break"
    }

    /** The match finished; [winner] is null when a continued series ends level. */
    data class MatchOver(val winner: Side?) : MatchEvent {
        // The voice confirmation already names the winner.
        override val announcement: String? get() = null
    }

    companion object {
        const val INTERVAL_SECONDS = 60
        const val GAME_BREAK_SECONDS = 120
    }
}

/**
 * When intervals, end changes and breaks happen (identical for 3×15, 3×21 and Custom, which only
 * differ in [ScoreConfig.intervalPoint]):
 * - mid-game interval: the first time in a game that the leading score reaches the interval point;
 * - change of ends: after each game, and in the deciding game when a side first reaches the interval point;
 * - between games: a break; at the end, the match is over.
 */
object MatchEvents {
    /**
     * Events caused by going from [previous] to [current] by scoring a rally. Pure: it knows nothing
     * about what was already announced (see [MatchPromptTracker] for that).
     */
    fun after(previous: MatchScore, current: MatchScore, format: ScoreConfig = current.config): List<MatchEvent> {
        // A new match with other settings is not a rally (singles/doubles may change mid-match).
        if (previous.config.copy(matchType = current.config.matchType) != current.config) return emptyList()
        val gamesBefore = previous.finishedSets.size
        val gamesAfter = current.finishedSets.size
        if (gamesAfter == gamesBefore + 1 && current.finishedSets.take(gamesBefore) == previous.finishedSets) {
            return if (current.finished) {
                listOf(MatchEvent.MatchOver(current.winner))
            } else {
                listOf(MatchEvent.ChangeEnds(midGame = false), MatchEvent.GameBreak())
            }
        }
        if (gamesAfter != gamesBefore || current.finished) return emptyList()
        val point = format.intervalPoint
        if (previous.leadingPoints >= point || current.leadingPoints < point) return emptyList()
        return buildList {
            add(MatchEvent.MidGameInterval())
            if (current.isDecidingGame) add(MatchEvent.ChangeEnds(midGame = true))
        }
    }

    /** Whether the moment that raised [events] still stands at [score] (Undo can take it back). */
    fun stillCurrent(events: List<MatchEvent>, gamesWhenRaised: Int, score: MatchScore): Boolean {
        if (score.finishedSets.size != gamesWhenRaised) return false
        return when {
            events.any { it is MatchEvent.MidGameInterval } -> score.leadingPoints >= score.config.intervalPoint
            events.any { it is MatchEvent.MatchOver } -> score.finished
            else -> true
        }
    }
}

/**
 * Events raised by one rally, as shown on the scoreboard.
 * [fresh] is false when the same moment was already announced (Undo, then the same point again):
 * the banner comes back with its original countdown, but there's no second haptic or announcement.
 */
data class MatchPrompt(
    val id: Int,
    val events: List<MatchEvent>,
    val gamesWhenRaised: Int,
    val startedAtMillis: Long,
    val fresh: Boolean
) {
    /** Countdown length: the interval or the between-games break; 0 when there's nothing to time. */
    val seconds: Int
        get() = events.firstNotNullOfOrNull {
            when (it) {
                is MatchEvent.MidGameInterval -> it.seconds
                is MatchEvent.GameBreak -> it.seconds
                else -> null
            }
        } ?: 0

    fun secondsLeft(nowMillis: Long): Int =
        (seconds - ((nowMillis - startedAtMillis) / 1000).toInt()).coerceIn(0, seconds)

    /** "Interval. Change ends." — null when nothing needs saying. */
    val announcement: String?
        get() = events.mapNotNull { it.announcement }.takeIf { it.isNotEmpty() }?.joinToString(". ", postfix = ".")
}

/**
 * Remembers which moments were already announced in the current match, so the same moment never
 * prompts twice (for example 8–5, Undo, 8–5 again), while a genuinely new crossing still does:
 * after Undo takes the score back below the interval point, reaching it at another score
 * (8–6) prompts again.
 */
class MatchPromptTracker {
    private data class Moment(val games: List<FinishedSet>, val pointsA: Int, val pointsB: Int)

    /** Each announced moment and when it was first raised. */
    private val announced = mutableMapOf<Moment, Long>()
    private var nextId = 1

    /** The prompt to show after a rally took the board from [previous] to [current], or null. */
    fun onRally(previous: MatchScore, current: MatchScore, nowMillis: Long): MatchPrompt? {
        val events = MatchEvents.after(previous, current)
        if (events.isEmpty()) return null
        val moment = Moment(current.finishedSets, current.pointsA, current.pointsB)
        val first = announced[moment]
        if (first == null) announced[moment] = nowMillis
        return MatchPrompt(nextId++, events, current.finishedSets.size, first ?: nowMillis, fresh = first == null)
    }

    /** A new or loaded match: nothing has been announced in it. */
    fun reset() = announced.clear()
}
