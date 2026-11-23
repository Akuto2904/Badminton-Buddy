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
    val completed: Boolean
) {
    val setsA: Int get() = sets.count { it.winner == Side.A }
    val setsB: Int get() = sets.count { it.winner == Side.B }
    /** Winner of a completed match; null while in progress or when a continued series is level. */
    val winner: Side? get() = if (completed) ScoreRules.leader(sets) else null

    fun label(side: Side): String = names.team(side, config.matchType)

    /**
     * Rebuilds the scoreboard state so the match can be resumed or continued. An in-progress record whose
     * sets already decide the best-of (an interrupted continued series) resumes as a one-more-set series,
     * so the next set can't wrongly end the match on best-of rules.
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
            completed = row.status == STATUS_COMPLETED
        )
    }
}

/** Overall record between two sides (players or doubles pairs), oriented X vs Y alphabetically. */
data class HeadToHeadRecord(
    val nameX: String,
    val nameY: String,
    val matchesWonX: Int,
    val matchesWonY: Int,
    /** Completed series that ended level on sets. */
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

    private fun normalize(name: String) = name.trim().replace(Regex("\\s+"), " ").lowercase()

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

/** Match history for the signed-in account only; other accounts' records are never read or changed. */
class MatchHistoryRepository internal constructor(
    private val database: BadmintonDatabase,
    private val owners: HistoryOwnerScope
) {
    private val queries = database.matchHistoryQueries

    /**
     * Inserts or updates the record for the scoreboard's current state and returns its id.
     * A match with no completed sets isn't worth keeping: any existing record is removed and null returned.
     */
    suspend fun save(
        id: Long?,
        score: MatchScore,
        names: PlayerNames,
        nowMillis: Long = currentTimeMillis()
    ): Long? {
        val owner = owners.currentOwner() ?: return null
        return saveFor(owner, id, score, names, nowMillis)
    }

    private suspend fun saveFor(
        owner: String,
        id: Long?,
        score: MatchScore,
        names: PlayerNames,
        nowMillis: Long
    ): Long? = withContext(Dispatchers.Default) {
        if (score.finishedSets.isEmpty()) {
            id?.let { queries.deleteMatchById(it, owner) }
            return@withContext null
        }
        val config = score.config
        val sets = SavedMatch.encodeSets(score.finishedSets)
        val status = if (score.finished) STATUS_COMPLETED else STATUS_IN_PROGRESS
        val n = names.entries.map { it.trim() }
        database.transactionWithResult {
            // A record id from another account counts as missing, so it is never overwritten.
            val exists = id != null && queries.selectMatchById(id, owner).executeAsOneOrNull() != null
            if (exists) {
                queries.updateMatch(
                    updatedAtMillis = nowMillis,
                    matchType = config.matchType.name,
                    nameA1 = n[0], nameA2 = n[1], nameB1 = n[2], nameB2 = n[3],
                    targetPoints = config.targetPoints.toLong(),
                    bestOf = config.bestOf.toLong(),
                    winByTwo = if (config.winByTwo) 1L else 0L,
                    setsA = score.setsA.toLong(),
                    setsB = score.setsB.toLong(),
                    setScores = sets,
                    status = status,
                    id = id!!,
                    ownerEmail = owner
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
                    winByTwo = if (config.winByTwo) 1L else 0L,
                    setsA = score.setsA.toLong(),
                    setsB = score.setsB.toLong(),
                    setScores = sets,
                    status = status,
                    ownerEmail = owner
                )
                queries.lastInsertedMatchId().executeAsOne()
            }
        }
    }

    fun observeAll(): Flow<List<SavedMatch>> = owners.scoped(emptyList()) { owner ->
        queries.selectAllMatches(owner).asFlow().mapToList(Dispatchers.Default).map { rows -> rows.map(SavedMatch::from) }
    }

    fun observe(id: Long): Flow<SavedMatch?> = owners.scoped(null) { owner ->
        queries.selectMatchById(id, owner).asFlow().mapToOneOrNull(Dispatchers.Default).map { it?.let(SavedMatch::from) }
    }

    suspend fun load(id: Long): SavedMatch? {
        val owner = owners.currentOwner() ?: return null
        return withContext(Dispatchers.Default) {
            queries.selectMatchById(id, owner).executeAsOneOrNull()?.let(SavedMatch::from)
        }
    }

    suspend fun delete(id: Long) {
        val owner = owners.currentOwner() ?: return
        withContext(Dispatchers.Default) { queries.deleteMatchById(id, owner) }
    }
}
