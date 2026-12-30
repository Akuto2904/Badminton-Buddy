package com.example.badmintonbuddy

import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToList
import com.example.badmintonbuddy.db.BadmintonDatabase
import com.example.badmintonbuddy.db.SavedDrillPattern
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

/** The player's own footwork patterns. Built-in ones are in [BuiltInPatterns] and can't be changed. */
class DrillPatternRepository internal constructor(private val database: BadmintonDatabase) {
    private val queries = database.drillPatternsQueries

    /** Newest first. Rows this app version can't play are left out. */
    fun observeAll(): Flow<List<DrillPattern>> =
        queries.selectAllPatterns().asFlow().mapToList(Dispatchers.Default).map { it.mapNotNull(::fromRow) }

    private fun fromRow(row: SavedDrillPattern): DrillPattern? =
        PatternRules.fromStored(row.id, row.name, row.description, row.steps, row.version)

    /**
     * Saves a new pattern, or the changes to [id]. A name that another pattern already has is refused.
     * Throws [IllegalArgumentException] with a message for the player when it can't be saved.
     */
    suspend fun save(id: String?, name: String, description: String, steps: List<PatternStep>): DrillPattern =
        withContext(Dispatchers.Default) {
            val cleanName = PatternRules.cleanText(name, PatternRules.MAX_NAME)
            val cleanDescription = PatternRules.cleanText(description, PatternRules.MAX_DESCRIPTION)
            PatternRules.problem(cleanName, cleanDescription, steps)?.let { throw IllegalArgumentException(it) }
            database.transactionWithResult {
                val rows = queries.selectAllPatterns().executeAsList()
                val taken = rows.filter { it.id != id }.map { it.name } + BuiltInPatterns.ALL.map { it.name }
                require(taken.none { it.equals(cleanName, ignoreCase = true) }) { "You already have a pattern with that name." }
                val pattern = DrillPattern(id ?: PatternRules.newId(), cleanName, cleanDescription, steps)
                if (rows.any { it.id == id }) {
                    queries.updatePattern(cleanName, cleanDescription, PatternRules.encodeSteps(steps), pattern.version.toLong(), pattern.id)
                } else {
                    insert(pattern)
                }
                pattern
            }
        }

    /** Adds a shared pattern under a free name, so nothing already here is overwritten. */
    suspend fun import(name: String, description: String, steps: List<PatternStep>): DrillPattern =
        withContext(Dispatchers.Default) {
            PatternRules.problem(name, description, steps)?.let { throw IllegalArgumentException(it) }
            database.transactionWithResult {
                val taken = queries.selectAllPatterns().executeAsList().map { it.name } + BuiltInPatterns.ALL.map { it.name }
                DrillPattern(PatternRules.newId(), PatternRules.uniqueName(name, taken), description, steps).also(::insert)
            }
        }

    private fun insert(pattern: DrillPattern) = queries.insertPattern(
        pattern.id, pattern.name, pattern.description, PatternRules.encodeSteps(pattern.steps),
        pattern.version.toLong(), currentTimeMillis()
    )

    suspend fun delete(id: String) {
        withContext(Dispatchers.Default) { queries.deletePatternById(id) }
    }
}
