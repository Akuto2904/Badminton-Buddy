package com.example.badmintonbuddy

import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToList
import app.cash.sqldelight.coroutines.mapToOneOrNull
import com.example.badmintonbuddy.db.BadmintonDatabase
import com.example.badmintonbuddy.db.MatchRecord
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

const val MATCH_HISTORY_DESTINATION = "Match History"
const val MATCH_DESTINATION_PREFIX = "match:"

fun matchDestination(id: Long) = "$MATCH_DESTINATION_PREFIX$id"

private const val STATUS_IN_PROGRESS = "IN_PROGRESS"
private const val STATUS_COMPLETED = "COMPLETED"

/** A match (or continued series) as stored in history. */
data class SavedMatch(
    val id: Long,
    val createdAtMillis: Long,
    val updatedAtMillis: Long,
    val config: ScoreConfig,
    val names: PlayerNames,
    val sets: List<FinishedSet>,
    val completed: Boolean,
    /** When the scores or names were corrected in Match history; null = never. */
    val editedAtMillis: Long? = null
) {
    val edited: Boolean get() = editedAtMillis != null

    val setsA: Int get() = sets.count { it.winner == Side.A }
    val setsB: Int get() = sets.count { it.winner == Side.B }
    /** Winner of a completed match; null while in progress or when a continued series is level. */
    val winner: Side? get() = if (completed) ScoreRules.leader(sets) else null

    fun label(side: Side): String = names.team(side, config.matchType)

    /**
     * Rebuilds the scoreboard state so the match can be resumed or continued. An in-progress record whose
     * games already decide the best-of (an interrupted continued series) resumes as a one-more-game series,
     * so the next game can't wrongly end the match on best-of rules.
     */
    fun toMatchScore(): MatchScore {
        val alreadyDecided = maxOf(setsA, setsB) >= config.setsToWin
        return MatchScore(
            config = config,
            finishedSets = sets,
            finished = completed,
            winner = winner,
            server = sets.lastOrNull()?.winner ?: Side.A,
            setLimit = if (!completed && alreadyDecided) sets.size + 1 else null
        )
    }

    companion object {
        fun encodeSets(sets: List<FinishedSet>): String = sets.joinToString(";") { "${it.pointsA}-${it.pointsB}" }

        /** Tolerant: malformed entries are skipped. */
        fun decodeSets(encoded: String): List<FinishedSet> = encoded.split(';').mapNotNull { entry ->
            val parts = entry.split('-')
            if (parts.size != 2) return@mapNotNull null
            val a = parts[0].trim().toIntOrNull() ?: return@mapNotNull null
            val b = parts[1].trim().toIntOrNull() ?: return@mapNotNull null
            if (a == b || a < 0 || b < 0) null else FinishedSet(a, b)
        }

        fun from(row: MatchRecord): SavedMatch = SavedMatch(
            id = row.id,
            createdAtMillis = row.createdAtMillis,
            updatedAtMillis = row.updatedAtMillis,
            config = ScoreConfig(
                bestOf = row.bestOf.toInt().takeIf { it == 1 || it == 3 } ?: 3,
                targetPoints = ScoreConfig.clampTarget(row.targetPoints.toInt()),
                winByTwo = row.winByTwo != 0L,
                matchType = MatchType.entries.firstOrNull { it.name == row.matchType } ?: MatchType.SINGLES
            ),
            names = PlayerNames(listOf(row.nameA1, row.nameA2, row.nameB1, row.nameB2)),
            sets = decodeSets(row.setScores),
            completed = row.status == STATUS_COMPLETED,
            editedAtMillis = row.editedAtMillis
        )
    }
}

/** Rules for correcting a saved match's game scores. */
object MatchEdit {
    sealed interface Result {
        data class Saved(val match: SavedMatch) : Result
        data class Invalid(val problems: List<String>) : Result
    }

    /**
     * Null when [pointsA]–[pointsB] is a score a game in [config] can end on; otherwise why not.
     * A final score is valid when it has a winner and the score one point earlier didn't, so in 3×15
     * 15–13, 16–14 and 21–20 are valid but 15–14, 17–14 and 22–20 are not.
     */
    fun gameProblem(pointsA: Int, pointsB: Int, config: ScoreConfig): String? {
        if (pointsA < 0 || pointsB < 0) return "Scores can't be negative."
        if (pointsA == pointsB) return "A game needs exactly one winner."
        val winner = if (pointsA > pointsB) Side.A else Side.B
        val high = maxOf(pointsA, pointsB)
        val low = minOf(pointsA, pointsB)
        val cap = if (config.winByTwo) config.pointCap else config.targetPoints
        if (high > cap) return "No game goes past $cap in this format."
        if (ScoreRules.setWinner(pointsA, pointsB, config) != winner) {
            return if (high < config.targetPoints) "The game isn't finished: it's played to ${config.targetPoints}."
            else "The game isn't finished: at $high–$low the winner needs a 2-point lead."
        }
        val before = if (winner == Side.A) ScoreRules.setWinner(pointsA - 1, pointsB, config)
        else ScoreRules.setWinner(pointsA, pointsB - 1, config)
        if (before != null) return "The game would have ended earlier, so $high–$low can't be a final score."
        return null
    }

    /** Problems with the corrected [games], each prefixed with its game number; empty = valid. */
    fun validate(games: List<FinishedSet>, config: ScoreConfig, expectedGames: Int = games.size): List<String> {
        if (games.size != expectedGames || games.isEmpty()) return listOf("Every game needs a score.")
        return games.mapIndexedNotNull { index, game ->
            gameProblem(game.pointsA, game.pointsB, config)?.let { "Game ${index + 1}: $it" }
        }
    }

    /** Parses a score field; blank or non-numeric is null. */
    fun parsePoints(text: String): Int? = text.trim().takeIf { it.length in 1..3 }?.toIntOrNull()
}

/** Overall record between two sides (players or doubles pairs), oriented X vs Y alphabetically. */
data class HeadToHeadRecord(
    val nameX: String,
    val nameY: String,
    val matchesWonX: Int,
    val matchesWonY: Int,
    /** Completed series that ended level on games. */
    val levelMatches: Int,
    val inProgress: Int,
    val setsWonX: Int,
    val setsWonY: Int,
    val pointsX: Int,
    val pointsY: Int,
    val lastPlayedMillis: Long,
    val matchIds: List<Long>
) {
    val matchesPlayed: Int get() = matchesWonX + matchesWonY + levelMatches + inProgress
}

/** Totals matches, games and points for each pair of opponents. */
object HeadToHead {
    /**
     * Identity of one side, ignoring case, spacing and (in doubles) partner order, so "Lin & Chen"
     * and "chen & lin" count as the same pair.
     */
    fun sideKey(match: SavedMatch, side: Side): String {
        val type = match.config.matchType
        return if (type == MatchType.SINGLES) {
            normalize(match.names.player(side, 0, type))
        } else {
            listOf(0, 1).map { normalize(match.names.player(side, it, type)) }.sorted().joinToString(" & ")
        }
    }

    internal fun normalize(name: String) = name.trim().replace(Regex("\\s+"), " ").lowercase()

    fun summarize(matches: List<SavedMatch>): List<HeadToHeadRecord> =
        matches.filter { it.sets.isNotEmpty() }
            .groupBy { match ->
                val a = sideKey(match, Side.A)
                val b = sideKey(match, Side.B)
                if (a <= b) a to b else b to a
            }
            .map { (key, group) ->
                val latest = group.maxBy { it.updatedAtMillis }
                // Display names come from the most recent match, oriented to the key.
                val latestAIsX = sideKey(latest, Side.A) == key.first
                val nameX = latest.label(if (latestAIsX) Side.A else Side.B)
                val nameY = latest.label(if (latestAIsX) Side.B else Side.A)
                var wonX = 0; var wonY = 0; var level = 0; var open = 0
                var setsX = 0; var setsY = 0; var pointsX = 0; var pointsY = 0
                group.forEach { match ->
                    val xSide = if (sideKey(match, Side.A) == key.first) Side.A else Side.B
                    val sX = if (xSide == Side.A) match.setsA else match.setsB
                    val sY = match.sets.size - sX
                    setsX += sX; setsY += sY
                    match.sets.forEach { set ->
                        pointsX += if (xSide == Side.A) set.pointsA else set.pointsB
                        pointsY += if (xSide == Side.A) set.pointsB else set.pointsA
                    }
                    when {
                        !match.completed -> open++
                        match.winner == null -> level++
                        match.winner == xSide -> wonX++
                        else -> wonY++
                    }
                }
                HeadToHeadRecord(
                    nameX, nameY, wonX, wonY, level, open, setsX, setsY, pointsX, pointsY,
                    lastPlayedMillis = latest.updatedAtMillis,
                    matchIds = group.sortedByDescending { it.updatedAtMillis }.map { it.id }
                )
            }
            .sortedByDescending { it.lastPlayedMillis }
}

/** Match history, stored in the app-private database. */
class MatchHistoryRepository internal constructor(
    private val database: BadmintonDatabase
) {
    private val queries = database.matchHistoryQueries

    /**
     * Inserts or updates the record for the scoreboard's current state and returns its id.
     * A match with no completed games isn't worth keeping: any existing record is removed and null returned.
     */
    suspend fun save(
        id: Long?,
        score: MatchScore,
        names: PlayerNames,
        nowMillis: Long = currentTimeMillis()
    ): Long? = withContext(Dispatchers.Default) {
        if (score.finishedSets.isEmpty()) {
            id?.let { queries.deleteMatchById(it) }
            return@withContext null
        }
        val config = score.config
        val sets = SavedMatch.encodeSets(score.finishedSets)
        val status = if (score.finished) STATUS_COMPLETED else STATUS_IN_PROGRESS
        val n = names.entries.map { it.trim() }
        database.transactionWithResult {
            val exists = id != null && queries.selectMatchById(id).executeAsOneOrNull() != null
            if (exists) {
                queries.updateMatch(
                    updatedAtMillis = nowMillis,
                    matchType = config.matchType.name,
                    nameA1 = n[0], nameA2 = n[1], nameB1 = n[2], nameB2 = n[3],
                    targetPoints = config.targetPoints.toLong(),
                    bestOf = config.bestOf.toLong(),
                    winByTwo = config.winByTwo.toDbLong(),
                    setsA = score.setsA.toLong(),
                    setsB = score.setsB.toLong(),
                    setScores = sets,
                    status = status,
                    id = id
                )
                id
            } else {
                queries.insertMatch(
                    createdAtMillis = nowMillis,
                    updatedAtMillis = nowMillis,
                    matchType = config.matchType.name,
                    nameA1 = n[0], nameA2 = n[1], nameB1 = n[2], nameB2 = n[3],
                    targetPoints = config.targetPoints.toLong(),
                    bestOf = config.bestOf.toLong(),
                    winByTwo = config.winByTwo.toDbLong(),
                    setsA = score.setsA.toLong(),
                    setsB = score.setsB.toLong(),
                    setScores = sets,
                    status = status,
                    editedAtMillis = null
                )
                queries.lastInsertedMatchId().executeAsOne()
            }
        }
    }

    /**
     * Corrects a finished match: each game's final score and the player names. Every game is checked
     * against the match's format ([MatchEdit.validate]); the match winner and game counts are then
     * recomputed from the corrected games, so head-to-head and Progress follow. The play times are
     * kept; [nowMillis] is stored as the edit time ("Edited").
     */
    suspend fun edit(
        id: Long,
        games: List<FinishedSet>,
        names: PlayerNames,
        nowMillis: Long = currentTimeMillis()
    ): MatchEdit.Result = withContext(Dispatchers.Default) {
        database.transactionWithResult {
            val saved = queries.selectMatchById(id).executeAsOneOrNull()?.let(SavedMatch::from)
                ?: return@transactionWithResult MatchEdit.Result.Invalid(listOf("This match is no longer in your history."))
            if (!saved.completed) {
                return@transactionWithResult MatchEdit.Result.Invalid(listOf("Only finished matches can be edited."))
            }
            val problems = MatchEdit.validate(games, saved.config, expectedGames = saved.sets.size)
            if (problems.isNotEmpty()) return@transactionWithResult MatchEdit.Result.Invalid(problems)
            val n = names.entries.map { it.trim() }
            queries.editMatch(
                nameA1 = n[0], nameA2 = n[1], nameB1 = n[2], nameB2 = n[3],
                setsA = games.count { it.winner == Side.A }.toLong(),
                setsB = games.count { it.winner == Side.B }.toLong(),
                setScores = SavedMatch.encodeSets(games),
                editedAtMillis = nowMillis,
                id = id
            )
            MatchEdit.Result.Saved(saved.copy(names = PlayerNames(n), sets = games, editedAtMillis = nowMillis))
        }
    }

    fun observeAll(): Flow<List<SavedMatch>> =
        queries.selectAllMatches().asFlow().mapToList(Dispatchers.Default).map { rows -> rows.map(SavedMatch::from) }

    fun observe(id: Long): Flow<SavedMatch?> =
        queries.selectMatchById(id).asFlow().mapToOneOrNull(Dispatchers.Default).map { it?.let(SavedMatch::from) }

    suspend fun load(id: Long): SavedMatch? = withContext(Dispatchers.Default) {
        queries.selectMatchById(id).executeAsOneOrNull()?.let(SavedMatch::from)
    }

    suspend fun delete(id: Long) {
        withContext(Dispatchers.Default) { queries.deleteMatchById(id) }
    }
}
