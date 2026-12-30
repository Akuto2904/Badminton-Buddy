package com.example.badmintonbuddy

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

const val SCOREKEEPING_DESTINATION = "Scorekeeping"

enum class Side(val label: String) {
    A("Player / Team A"), B("Player / Team B");

    val other: Side get() = if (this == A) B else A
}

enum class MatchType(val label: String) { SINGLES("Singles"), DOUBLES("Doubles") }

/** A service court as seen by the player standing in it (facing the net). */
enum class CourtBox(val label: String) { RIGHT("Right"), LEFT("Left") }

/**
 * Optional custom names. Blank entries fall back to defaults: "Player 1"/"Player 2" in singles,
 * P1–P4 in doubles (team A = P1 & P2, team B = P3 & P4). Index 0/1 = team A, 2/3 = team B.
 */
data class PlayerNames(val entries: List<String> = List(4) { "" }) {
    init { require(entries.size == 4) }

    fun withName(index: Int, name: String) =
        PlayerNames(entries.toMutableList().also { it[index] = name.take(MAX_NAME_LENGTH) })

    /** [playerIndex] is 0 or 1 within [side]'s team. */
    fun player(side: Side, playerIndex: Int, type: MatchType): String {
        val index = (if (side == Side.A) 0 else 2) + if (type == MatchType.SINGLES) 0 else playerIndex
        val custom = entries[index].trim()
        if (custom.isNotEmpty()) return custom
        return if (type == MatchType.SINGLES) "Player ${if (side == Side.A) 1 else 2}" else "P${index + 1}"
    }

    fun team(side: Side, type: MatchType): String {
        if (type == MatchType.SINGLES) return player(side, 0, type)
        val letter = if (side == Side.A) "A" else "B"
        return "Team $letter (${player(side, 0, type)} & ${player(side, 1, type)})"
    }

    /** Short label for tight spaces: the custom name, or "Team A"/"Player 1". */
    fun short(side: Side, type: MatchType): String =
        if (type == MatchType.SINGLES) player(side, 0, type) else "Team ${if (side == Side.A) "A" else "B"}"

    companion object {
        const val MAX_NAME_LENGTH = 20
    }
}

/** Who serves and receives right now, and from which service courts. */
data class ServiceState(
    val servingSide: Side,
    val box: CourtBox,
    /** Player index (0/1) within each team; always 0 in singles. */
    val serverIndex: Int,
    val receiverIndex: Int
) {
    val receivingSide: Side get() = servingSide.other
}

/**
 * The format of a match: points per game, best of, and win-by-two. A badminton match is played in games, and
 * the app says so everywhere; the "sets" in names here and in the database are those same games.
 */
data class ScoreConfig(
    /** 1 or 3 games. */
    val bestOf: Int = 3,
    /** 11, 15 or 21 points per game. */
    val targetPoints: Int = 21,
    /** BWF deuce: win by 2, with a hard cap (30 for 21-point games). Off = first to the target wins. */
    val winByTwo: Boolean = true,
    /** Affects names and court positions only; scoring is identical. */
    val matchType: MatchType = MatchType.SINGLES
) {
    val setsToWin: Int get() = bestOf / 2 + 1

    /** BWF 3×15, BWF 3×21 or Custom; derived from the settings. */
    val format: ScoringFormat get() = ScoringFormat.of(this)

    /**
     * Halfway point: the mid-game interval starts when the leading score reaches it, and in the
     * deciding game the players change ends when a side first reaches it. 15 → 8, 21 → 11;
     * custom targets use ceil(target / 2).
     */
    val intervalPoint: Int get() = (targetPoints + 1) / 2
    /** Cap used with win-by-two: 21 → 30 (BWF), 15 → 21, 11 → 15; custom targets cap 9 points later. */
    val pointCap: Int get() = when (targetPoints) {
        21 -> 30
        15 -> 21
        11 -> 15
        else -> targetPoints + 9
    }

    companion object {
        const val MIN_TARGET = 1
        const val MAX_TARGET = 99
        const val DEFAULT_TARGET = 21
        val PRESET_TARGETS = listOf(11, 15, 21)

        /** BWF 3×15: the standard from January 2027 and the app's default for new installs. */
        val STANDARD_15 = ScoreConfig(bestOf = 3, targetPoints = 15, winByTwo = true)

        /** BWF 3×21: the classic system, still approved; what the app used before formats existed. */
        val CLASSIC_21 = ScoreConfig(bestOf = 3, targetPoints = 21, winByTwo = true)

        fun clampTarget(points: Int): Int = points.coerceIn(MIN_TARGET, MAX_TARGET)

        /** Parses user input; blank or non-numeric falls back to [fallback], numbers are clamped to 1–99. */
        fun parseTarget(text: String, fallback: Int = DEFAULT_TARGET): Int =
            text.trim().toIntOrNull()?.let(::clampTarget) ?: fallback
    }
}

data class FinishedSet(val pointsA: Int, val pointsB: Int) {
    val winner: Side get() = if (pointsA > pointsB) Side.A else Side.B
}

data class MatchScore(
    val config: ScoreConfig = ScoreConfig(),
    val pointsA: Int = 0,
    val pointsB: Int = 0,
    val finishedSets: List<FinishedSet> = emptyList(),
    /** Who won the last rally (and therefore serves next); A serves first. */
    val server: Side = Side.A,
    /** Match (or continued series) winner; null while playing, or if a continued series ends level. */
    val winner: Side? = null,
    /** True once the match is over; no more points can be scored until it is continued. */
    val finished: Boolean = false,
    /**
     * Set by "Continue match / Add game": the match ends once this many games are complete, instead of
     * using best-of. Null for a normal best-of match.
     */
    val setLimit: Int? = null,
    /** Doubles: index (0/1) of the team-A player currently in team A's right service court. */
    val rightPlayerA: Int = 0,
    /** Doubles: index (0/1) of the team-B player currently in team B's right service court. */
    val rightPlayerB: Int = 0
) {
    fun rightPlayer(side: Side) = if (side == Side.A) rightPlayerA else rightPlayerB

    /** Index of [side]'s player standing in [box]. */
    fun playerIn(side: Side, box: CourtBox): Int =
        if (box == CourtBox.RIGHT) rightPlayer(side) else 1 - rightPlayer(side)

    /**
     * BWF: the server stands in the right court on an even score and the left on odd; the receiver is
     * diagonally opposite, i.e. in the receiving team's court with the same name.
     */
    val service: ServiceState
        get() {
            val box = if (points(server) % 2 == 0) CourtBox.RIGHT else CourtBox.LEFT
            return if (config.matchType == MatchType.SINGLES) {
                ServiceState(server, box, 0, 0)
            } else {
                ServiceState(server, box, playerIn(server, box), playerIn(server.other, box))
            }
        }
    /** Something has been scored, and the match isn't over. */
    val underWay: Boolean get() = !finished && (finishedSets.isNotEmpty() || pointsA > 0 || pointsB > 0)
    val setsA: Int get() = finishedSets.count { it.winner == Side.A }
    val setsB: Int get() = finishedSets.count { it.winner == Side.B }
    val currentSetNumber: Int get() = finishedSets.size + 1
    fun points(side: Side) = if (side == Side.A) pointsA else pointsB
    fun sets(side: Side) = if (side == Side.A) setsA else setsB
    /** BWF: serve from the right court on an even score, left on odd. */
    val serveFromRight: Boolean get() = points(server) % 2 == 0

    /**
     * The game being played could decide the match: both sides are one game from winning (so a
     * one-game match is always deciding). Extra games added with "Continue match" never count.
     */
    val isDecidingGame: Boolean
        get() = !finished && setLimit == null &&
            setsA == config.setsToWin - 1 && setsB == config.setsToWin - 1

    /** Leading score in the current game. */
    val leadingPoints: Int get() = maxOf(pointsA, pointsB)

    /**
     * True when the sides stand at the opposite ends from where they started the match: they change
     * ends after every game, and once more in the deciding game when a side first reaches the
     * interval point. Derived from the score, so Undo puts the ends back too.
     */
    val endsSwapped: Boolean
        get() {
            val midGameChange = isDecidingGame && leadingPoints >= config.intervalPoint
            return (finishedSets.size % 2 == 1) != midGameChange
        }
}

/** BWF scoring as pure functions: a rally in, the next score out. */
object ScoreRules {
    fun setWinner(pointsA: Int, pointsB: Int, config: ScoreConfig): Side? {
        val target = config.targetPoints
        if (!config.winByTwo) {
            return when {
                pointsA >= target -> Side.A
                pointsB >= target -> Side.B
                else -> null
            }
        }
        val cap = config.pointCap
        return when {
            pointsA >= cap -> Side.A
            pointsB >= cap -> Side.B
            pointsA >= target && pointsA - pointsB >= 2 -> Side.A
            pointsB >= target && pointsB - pointsA >= 2 -> Side.B
            else -> null
        }
    }

    /**
     * Awards a rally; closes the game (and match) when won. No-op once the match is over.
     *
     * Doubles rotation (BWF): if the serving side wins, its two players swap service courts and the
     * same server continues; if the receiving side wins, nobody moves and service passes to them, taken
     * by whichever of their players stands in the court matching their new score (even = right).
     */
    fun addPoint(score: MatchScore, side: Side): MatchScore {
        if (score.finished) return score
        val a = score.pointsA + if (side == Side.A) 1 else 0
        val b = score.pointsB + if (side == Side.B) 1 else 0
        val setWinner = setWinner(a, b, score.config)
        if (setWinner == null) {
            val servingSideWon = side == score.server
            val swapA = servingSideWon && side == Side.A
            val swapB = servingSideWon && side == Side.B
            return score.copy(
                pointsA = a,
                pointsB = b,
                server = side,
                rightPlayerA = if (swapA) 1 - score.rightPlayerA else score.rightPlayerA,
                rightPlayerB = if (swapB) 1 - score.rightPlayerB else score.rightPlayerB
            )
        }
        val sets = score.finishedSets + FinishedSet(a, b)
        val limit = score.setLimit
        val (finished, matchWinner) = if (limit != null) {
            // Continued series: ends after the agreed extra game(s); the overall leader wins (or it's level).
            if (sets.size >= limit) true to leader(sets) else false to null
        } else {
            val setsWon = sets.count { it.winner == setWinner }
            if (setsWon >= score.config.setsToWin) true to setWinner else false to null
        }
        return score.copy(
            pointsA = 0,
            pointsB = 0,
            finishedSets = sets,
            server = setWinner, // the winner serves first in the next game
            winner = matchWinner,
            finished = finished,
            rightPlayerA = 0, // new game: default line-up (P1 / P3 start in the right court)
            rightPlayerB = 0
        )
    }

    /** Side with more games won, or null when level. */
    fun leader(sets: List<FinishedSet>): Side? {
        val a = sets.count { it.winner == Side.A }
        val b = sets.size - a
        return when {
            a > b -> Side.A
            b > a -> Side.B
            else -> null
        }
    }

    /**
     * Reopens a finished match for [extraSets] more game(s) on the same record. Games already played are
     * kept; the last game's winner serves first and the line-up resets as for any new game.
     */
    fun continueMatch(score: MatchScore, extraSets: Int = 1): MatchScore {
        if (!score.finished) return score
        return score.copy(
            pointsA = 0,
            pointsB = 0,
            winner = null,
            finished = false,
            setLimit = score.finishedSets.size + extraSets.coerceAtLeast(1),
            server = score.finishedSets.lastOrNull()?.winner ?: Side.A,
            rightPlayerA = 0,
            rightPlayerB = 0
        )
    }

    /** Manual override: hand the serve to the other side without changing points or positions. */
    fun switchServer(score: MatchScore): MatchScore =
        if (score.finished) score else score.copy(server = score.server.other)

    /** Manual override (e.g. at the start of a game): swap [side]'s two players between courts. */
    fun swapPositions(score: MatchScore, side: Side): MatchScore = when {
        score.finished -> score
        side == Side.A -> score.copy(rightPlayerA = 1 - score.rightPlayerA)
        else -> score.copy(rightPlayerB = 1 - score.rightPlayerB)
    }

    /** Corrects a mis-tap in the current game; never below zero and never reopens a finished game. */
    fun removePoint(score: MatchScore, side: Side): MatchScore {
        if (score.finished) return score
        return when (side) {
            Side.A -> score.copy(pointsA = (score.pointsA - 1).coerceAtLeast(0))
            Side.B -> score.copy(pointsB = (score.pointsB - 1).coerceAtLeast(0))
        }
    }

    fun resetSet(score: MatchScore): MatchScore =
        if (score.finished) score else score.copy(pointsA = 0, pointsB = 0)

    fun newMatch(config: ScoreConfig): MatchScore = MatchScore(config = config)
}

/**
 * Scoreboard state plus automatic match-history saving.
 *
 * Each match gets a token; the token → record-id map lets queued saves for the same match update one
 * row (never insert twice) and lets Undo step back into a previous match together with its record.
 * A match is saved whenever a game completes, the match finishes, or Undo changes the finished games.
 */
class ScorekeepingViewModel(
    private val repositoryProvider: () -> MatchHistoryRepository? = { DatabaseProvider.repository?.matches },
    /** Settings the first match starts with: the format last used on this phone. */
    initialConfig: ScoreConfig = ScoreConfig(),
    /** Called when the user picks other settings, so the next visit starts with them. */
    private val onConfigChange: (ScoreConfig) -> Unit = {},
    /** The "Interval and end-change prompts" setting. */
    private val promptsEnabled: () -> Boolean = { true },
    private val clock: () -> Long = ::currentTimeMillis,
    /** Called after each save with the record's id and when this sitting's first and last rallies ended. */
    private val onPlayed: (suspend (Long, PlaySpan) -> Unit)? = null
) : ViewModel() {
    var score by mutableStateOf(MatchScore(config = initialConfig))
        private set

    /**
     * The interval / change-of-ends / between-games prompt on show, or null. Cleared when dismissed,
     * when play resumes (the next rally), or when Undo takes back the moment that raised it.
     */
    var prompt by mutableStateOf<MatchPrompt?>(null)
        private set

    /** One tracker per match, so stepping back into a match with Undo keeps what was announced. */
    private val promptTrackers = mutableMapOf<Int, MatchPromptTracker>()
    private var hapticPromptId = 0
    private var spokenPromptId = 0

    /** History record of the match on the scoreboard, once it has at least one completed game. */
    var currentRecordId by mutableStateOf<Long?>(null)
        private set

    private data class Snapshot(val score: MatchScore, val token: Int)

    private val history = ArrayDeque<Snapshot>()
    val canUndo: Boolean get() = history.isNotEmpty()

    private var token = 0
    private var nextToken = 1
    private val recordIds = mutableMapOf<Int, Long>()
    /** When each match on the scoreboard was played: its record only has save times. */
    private val sittings = mutableMapOf<Int, PlaySpan>()
    private val saveMutex = Mutex()

    private fun update(next: MatchScore, newToken: Int = token, save: Boolean = true) {
        if (next == score && newToken == token) return
        history.addLast(Snapshot(score, token))
        if (history.size > MAX_UNDO) history.removeFirst()
        val previous = score
        score = next
        token = newToken
        currentRecordId = recordIds[token]
        dropStalePrompt()
        if (save) persistIfNeeded(previous)
    }

    fun addPoint(side: Side) {
        val previous = score
        val previousToken = token
        if (!previous.finished) noteRally()
        update(ScoreRules.addPoint(score, side))
        if (score == previous) return
        val raised = if (promptsEnabled()) {
            promptTrackers.getOrPut(previousToken) { MatchPromptTracker() }.onRally(previous, score, clock())
        } else null
        // A rally means play resumed, so an earlier interval or break prompt is over.
        prompt = raised
    }

    /** When the match on the scoreboard was last played. */
    val lastPlayedMillis: Long get() = sittings[token]?.end ?: clock()

    private fun noteRally() {
        val now = clock()
        val sitting = sittings[token]?.takeIf { now - it.end <= HealthWorkouts.SAME_SITTING_MILLIS }
        sittings[token] = sitting?.copy(end = now) ?: PlaySpan(now, now)
    }

    fun dismissPrompt() {
        prompt = null
    }

    /** True the first time [prompt] should buzz; false for repeats and for moments already announced. */
    fun claimPromptHaptic(prompt: MatchPrompt): Boolean {
        if (!prompt.fresh || prompt.id <= hapticPromptId) return false
        hapticPromptId = prompt.id
        return true
    }

    /** Like [claimPromptHaptic], for the spoken announcement (claimed by whoever speaks it first). */
    fun claimPromptSpeech(prompt: MatchPrompt): Boolean {
        if (!prompt.fresh || prompt.id <= spokenPromptId) return false
        spokenPromptId = prompt.id
        return true
    }

    private fun dropStalePrompt() {
        val current = prompt ?: return
        if (!promptsEnabled() || !MatchEvents.stillCurrent(current.events, current.gamesWhenRaised, score)) prompt = null
    }
    fun removePoint(side: Side) = update(ScoreRules.removePoint(score, side))
    fun resetSet() = update(ScoreRules.resetSet(score))

    /** Undoes the last change, including a game- or match-winning point; history follows. */
    fun undo() {
        val snapshot = history.removeLastOrNull() ?: return
        val previous = score
        val tokenChanged = snapshot.token != token
        score = snapshot.score
        token = snapshot.token
        currentRecordId = recordIds[token]
        dropStalePrompt()
        if (tokenChanged) persist() else persistIfNeeded(previous)
    }

    fun newMatch() = update(ScoreRules.newMatch(score.config), newToken = nextToken++)
    fun switchServer() = update(ScoreRules.switchServer(score))
    fun swapPositions(side: Side) = update(ScoreRules.swapPositions(score, side))

    /** Reopens a finished match for one more game on the same history record. */
    fun continueMatch() = update(ScoreRules.continueMatch(score))

    /**
     * Loads a saved match onto the scoreboard. With [addSet], a completed match is reopened for one more
     * game; an in-progress match simply resumes where it stopped.
     */
    fun loadMatch(saved: SavedMatch, addSet: Boolean) {
        val newToken = nextToken++
        recordIds[newToken] = saved.id
        names = saved.names
        val loaded = saved.toMatchScore()
        // The stored record already matches what's loaded, so nothing to save yet.
        update(if (addSet) ScoreRules.continueMatch(loaded) else loaded, newToken, save = false)
    }

    /**
     * The Scorekeeping screen's Voice scoring switch. Kept here rather than in the screen so it survives
     * rotation and leaving and returning to Scorekeeping during this app session; never saved to disk.
     */
    var voiceScoringOn by mutableStateOf(false)

    /** Names are setup, not score: kept out of the undo history, but saved to an existing record. */
    var names by mutableStateOf(PlayerNames())
        private set

    fun setName(index: Int, name: String) {
        names = names.withName(index, name)
        if (recordIds[token] != null) persist()
    }

    /** Switching singles/doubles keeps the current score (only labels and positions change). */
    fun setMatchType(type: MatchType) {
        if (type == score.config.matchType) return
        update(score.copy(config = score.config.copy(matchType = type)))
        onConfigChange(score.config)
    }

    /** Picks BWF 3×15 or 3×21 (a new match). Custom keeps the current settings until they're changed. */
    fun setFormat(format: ScoringFormat) {
        format.preset(score.config.matchType)?.let(::changeConfig)
    }

    /**
     * A saved match was corrected in Match history. If it's the one on the scoreboard, show the
     * corrected scores and names, and forget the undo history (which still holds the old scores and
     * would write them back over the correction).
     */
    fun refreshEditedMatch(saved: SavedMatch) {
        if (currentRecordId != saved.id) return
        history.clear()
        names = saved.names
        score = saved.toMatchScore()
        dropStalePrompt()
    }

    /** Changing the format starts a fresh match with the new settings. */
    fun setBestOf(sets: Int) = changeConfig(score.config.copy(bestOf = sets))
    fun setTargetPoints(points: Int) = changeConfig(score.config.copy(targetPoints = ScoreConfig.clampTarget(points)))
    fun setWinByTwo(enabled: Boolean) = changeConfig(score.config.copy(winByTwo = enabled))

    private fun changeConfig(config: ScoreConfig) {
        if (config == score.config) return
        update(ScoreRules.newMatch(config), newToken = nextToken++)
        onConfigChange(config)
    }

    private fun persistIfNeeded(previous: MatchScore) {
        val setsChanged = previous.finishedSets != score.finishedSets
        val becameFinished = score.finished && !previous.finished
        val typeChanged = previous.config.matchType != score.config.matchType && recordIds[token] != null
        // Reopening a finished match (finished → false) isn't saved until the extra game completes,
        // so an abandoned "Add game" leaves the stored record completed.
        if (setsChanged || becameFinished || typeChanged) persist()
    }

    private fun persist() {
        val repository = repositoryProvider() ?: return
        val snapshotScore = score
        val snapshotNames = names
        val snapshotToken = token
        val sitting = sittings[token]
        viewModelScope.launch {
            saveMutex.withLock {
                val id = runCatching {
                    repository.save(recordIds[snapshotToken], snapshotScore, snapshotNames)
                }.getOrElse {
                    logWarning("Scorekeeping", "Unable to save match history: ${it.message}")
                    return@withLock
                }
                if (id == null) recordIds.remove(snapshotToken) else recordIds[snapshotToken] = id
                if (snapshotToken == token) currentRecordId = id
                if (id != null && sitting != null) onPlayed?.invoke(id, sitting)
            }
        }
    }

    private companion object {
        const val MAX_UNDO = 100
    }
}
