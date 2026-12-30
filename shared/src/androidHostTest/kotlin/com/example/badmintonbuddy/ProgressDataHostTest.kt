package com.example.badmintonbuddy

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.example.badmintonbuddy.db.BadmintonDatabase
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The Progress date-range queries against a real SQLite database. */
class ProgressDataHostTest {
    private val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY).also { BadmintonDatabase.Schema.create(it) }
    private val repo = DrillHistoryRepository(driver)

    private fun drill(at: Long, pace: Double = 2.0) = BackupDrill(
        completedAtMillis = at, goalMode = "Rep Limit", totalSets = 1, totalReps = 10, paceSeconds = pace, zonesCount = 6,
        detailVersion = 1, sensorActive = true, averageSpeedMs = 2.1, topSpeedMs = 3.4, directionSpeeds = "FRONT_LEFT:4:21:34"
    )

    private fun match(created: Long, updated: Long) =
        BackupMatch(created, updated, "SINGLES", "Ana", "", "Ben", "", 21, 3, true, 2, 0, "21-3;21-5", "COMPLETED")

    @Test
    fun loadsRowsFromTheStartTimeButEveryTimeForStreaks() = runBlocking {
        repo.applyRestore(
            RestorePlan(false, listOf(drill(100), drill(2_000), drill(3_000, pace = 1.4)), listOf(match(50, 150), match(1_000, 2_500)), emptyList(), emptyList(), emptyList(), null)
        )
        val data = repo.observeProgressData(fromMillis = 2_000).first()
        assertEquals(listOf(3_000L, 2_000L), data.sessions.map { it.completedAtMillis })
        assertEquals(listOf(2_500L), data.matches.map { it.updatedAtMillis })
        assertEquals(listOf(100L, 2_000L, 3_000L, 50L, 150L, 1_000L, 2_500L).sorted(), data.activityMillis.sorted())
        assertEquals(1.4f, data.latestPaceSeconds)
        assertEquals(2.1f, data.sessions.first().averageSpeedMs)
        assertEquals(1, data.sessions.first().perDirection.size)
    }

    @Test
    fun rangeQueriesUseTheCompletedAtIndex() {
        fun plan(sql: String): String {
            val rows = mutableListOf<String>()
            driver.executeQuery(null, "EXPLAIN QUERY PLAN $sql", { cursor ->
                while (cursor.next().value) rows += cursor.getString(3).orEmpty()
                app.cash.sqldelight.db.QueryResult.Unit
            }, 0)
            return rows.joinToString(" | ")
        }
        val drills = plan("SELECT * FROM DrillHistory WHERE ownerEmail = 'local' AND completedAtMillis >= 0 ORDER BY completedAtMillis DESC")
        assertTrue("DrillHistory_owner" in drills, drills)
        val matches = plan("SELECT * FROM MatchRecord WHERE ownerEmail = 'local' AND updatedAtMillis >= 0 ORDER BY updatedAtMillis DESC")
        assertTrue("MatchRecord_owner" in matches, matches)
    }

    @Test
    fun emptyDatabaseHasNoPace() = runBlocking {
        val data = repo.observeProgressData(0).first()
        assertTrue(data.sessions.isEmpty() && data.activityMillis.isEmpty())
        assertEquals(null, data.latestPaceSeconds)
    }
}
