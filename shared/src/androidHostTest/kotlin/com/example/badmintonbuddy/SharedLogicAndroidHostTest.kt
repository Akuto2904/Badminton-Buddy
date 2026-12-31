package com.example.badmintonbuddy

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.example.badmintonbuddy.db.BadmintonDatabase
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SharedLogicAndroidHostTest {
    private fun win(score: MatchScore, side: Side) = (1..7).fold(score) { acc, _ -> ScoreRules.addPoint(acc, side) }

    private fun video(id: String) = YouTubeVideoItem(
        id = YouTubeVideoId(videoId = id),
        snippet = YouTubeVideoSnippet(title = "Video $id", description = "", thumbnails = YouTubeThumbnails())
    )

    private fun JdbcSqliteDriver.exec(sql: String) {
        execute(null, sql, 0)
    }

    private fun JdbcSqliteDriver.owners(table: String): Set<String> =
        executeQuery(null, "SELECT DISTINCT ownerEmail FROM $table", { cursor ->
            val owners = mutableSetOf<String>()
            while (cursor.next().value) owners += cursor.getString(0)!!
            app.cash.sqldelight.db.QueryResult.Value(owners)
        }, 0).value

    /**
     * A database from a build with accounts (schema 8): rows owned by two accounts plus rows saved
     * before data was per-account ('') or by the earlier no-accounts build ('local'). After 8.sqm
     * every row is visible without signing in, and duplicates are merged rather than lost.
     */
    @Test
    fun upgradingAnAccountsDatabaseKeepsEveryRowVisible() = runBlocking {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        try {
            // Schema 8 has the same tables as 9 (8.sqm only moves data), so create builds a v8 layout,
            // apart from MatchRecord.editedAtMillis (added by 9.sqm), which is already there; so only 8.sqm runs below.
            BadmintonDatabase.Schema.create(driver)
            driver.exec(
                "INSERT INTO DrillHistory (completedAtMillis, goalMode, totalSets, totalReps, paceSeconds, zonesCount, ownerEmail) VALUES " +
                    "(1000, 'Rep Limit', 1, 12, 2.0, 4, 'ana@club.com'), " +
                    "(2000, 'Rep Limit', 1, 8, 2.0, 4, 'ben@club.com'), " +
                    "(3000, 'Time Limit', 1, 5, 2.0, 4, ''), " +
                    "(4000, 'Time Limit', 1, 3, 2.0, 4, 'local')"
            )
            driver.exec(
                "INSERT INTO MatchRecord (createdAtMillis, updatedAtMillis, matchType, nameA1, nameA2, nameB1, nameB2, " +
                    "targetPoints, bestOf, winByTwo, setsA, setsB, setScores, status, ownerEmail) VALUES " +
                    "(1, 1, 'SINGLES', 'Ana', '', 'Ben', '', 7, 1, 0, 1, 0, '7-0', 'COMPLETED', 'ana@club.com'), " +
                    "(2, 2, 'SINGLES', 'Ben', '', 'Ana', '', 7, 1, 0, 1, 0, '7-3', 'COMPLETED', 'ben@club.com')"
            )
            driver.exec(
                "INSERT INTO SavedDrillPreset (name, goalMode, targetReps, targetDurationSeconds, totalSets, intervalSeconds, " +
                    "directionsCsv, fakeCuesEnabled, fakeDurationMs, fakeVarianceEnabled, fakeVarianceMs, " +
                    "movementVarianceEnabled, movementVarianceSeconds, ownerEmail) VALUES " +
                    "('Ana sprint', 'Rep Limit', 20, 120, 1, 2.0, '', 0, 0, 0, 0, 0, 0.0, 'ana@club.com'), " +
                    "('Ben sprint', 'Rep Limit', 20, 120, 1, 2.0, '', 0, 0, 0, 0, 0, 0.0, 'ben@club.com')"
            )
            // Both accounts bookmarked the serve guide; Ben also bookmarked net play.
            driver.exec(
                "INSERT INTO SavedTrainingSection (sectionId, category, title, subtitle, ownerEmail) VALUES " +
                    "('technique:serve', 'Serving', 'Serve', '', 'ana@club.com'), " +
                    "('technique:serve', 'Serving', 'Serve', '', 'ben@club.com'), " +
                    "('technique:net', 'Shot Selection', 'Net play', '', 'ben@club.com')"
            )
            // Both cached Serving; Ben's list is newer, so it is the one kept.
            driver.exec(
                "INSERT INTO CachedTutorialVideo (category, videoId, title, description, thumbnailUrl, cachedAtMillis, position, ownerEmail) VALUES " +
                    "('Serving', 'a1', 'A1', '', '', 100, 0, 'ana@club.com'), " +
                    "('Serving', 'a2', 'A2', '', '', 100, 1, 'ana@club.com'), " +
                    "('Serving', 'b1', 'B1', '', '', 200, 0, 'ben@club.com'), " +
                    "('Positioning', 'p1', 'P1', '', '', 50, 0, 'ana@club.com')"
            )

            BadmintonDatabase.Schema.migrate(driver, 8, 9)

            val repository = DrillHistoryRepository(driver)
            assertEquals(listOf(4000L, 3000L, 2000L, 1000L), repository.observeAllDrills().first().map { it.completedAtMillis })
            assertEquals(4L, repository.observeTotalSessions().first())
            assertEquals(28L, repository.observeLifetimeReps().first())
            assertEquals(2, repository.matches.observeAll().first().size)
            assertEquals(setOf("Ana sprint", "Ben sprint"), repository.observeDrillPresets().first().map { it.name }.toSet())
            assertEquals(
                setOf("technique:serve", "technique:net"),
                repository.observeSavedTrainingSections().first().map { it.sectionId }.toSet(),
                "duplicate bookmark merged into one"
            )
            assertEquals(listOf("b1"), repository.loadCachedTutorialVideos("Serving")!!.videos.map { it.id.videoId })
            assertEquals(listOf("p1"), repository.loadCachedTutorialVideos("Positioning")!!.videos.map { it.id.videoId })
            listOf("DrillHistory", "MatchRecord", "SavedDrillPreset", "SavedTrainingSection", "CachedTutorialVideo").forEach {
                assertEquals(setOf("local"), driver.owners(it), "$it rows all belong to the local profile")
            }

            // Upgraded rows stay editable: a bookmark and a match can be removed.
            repository.removeSavedTrainingSection("technique:serve")
            assertEquals(listOf("technique:net"), repository.observeSavedTrainingSections().first().map { it.sectionId })
            val anaMatch = repository.matches.observeAll().first().last()
            assertEquals(listOf(FinishedSet(7, 0)), anaMatch.sets)
            repository.matches.delete(anaMatch.id)
            assertEquals(1, repository.matches.observeAll().first().size)
        } finally {
            driver.close()
        }
    }

    @Test
    fun bookmarksPresetsAndTutorialCacheRoundTrip() = runBlocking {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        try {
            BadmintonDatabase.Schema.create(driver)
            val repository = DrillHistoryRepository(driver)

            repository.toggleSavedTrainingSection("technique:serve", "Serving", "Serve", "", currentlySaved = false)
            repository.toggleSavedTrainingSection("technique:serve", "Serving", "Serve", "", currentlySaved = false)
            assertEquals(1, repository.observeSavedTrainingSections().first().size, "saving twice keeps one bookmark")
            repository.toggleSavedTrainingSection("technique:serve", "Serving", "Serve", "", currentlySaved = true)
            assertEquals(emptyList(), repository.observeSavedTrainingSections().first())

            repository.saveDrillPreset("Sprint", DrillConfig(targetReps = 30))
            val preset = repository.observeDrillPresets().first().single()
            assertEquals(30L, preset.targetReps)
            repository.deleteDrillPreset(preset.id)
            assertEquals(emptyList(), repository.observeDrillPresets().first())

            assertNull(repository.loadCachedTutorialVideos("Serving"))
            repository.cacheTutorialVideos("Serving", listOf(video("a1"), video("a2")))
            repository.cacheTutorialVideos("Serving", listOf(video("b1")))
            assertEquals(listOf("b1"), repository.loadCachedTutorialVideos("Serving")!!.videos.map { it.id.videoId }, "refresh replaces the category")

            val day = 24L * 60 * 60 * 1_000
            repository.deleteOldTutorials(currentTimeMillis() + 29 * day)
            assertEquals(1, repository.loadCachedTutorialVideos("Serving")!!.videos.size, "kept for 30 days")
            repository.deleteOldTutorials(currentTimeMillis() + 31 * day)
            assertNull(repository.loadCachedTutorialVideos("Serving"), "older than YouTube allows")
        } finally {
            driver.close()
        }
    }

    @Test
    fun deleteAllDataErasesEveryTable() = runBlocking {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        try {
            BadmintonDatabase.Schema.create(driver)
            val repository = DrillHistoryRepository(driver)
            repository.logCompletedDrill("Rep Limit", totalSets = 1, totalReps = 12, paceSeconds = 1f, zonesCount = 2)
            repository.matches.save(null, win(MatchScore(config = ScoreConfig(targetPoints = 7, bestOf = 3)), Side.A), PlayerNames())
            repository.saveDrillPreset("Sprint", DrillConfig())
            repository.toggleSavedTrainingSection("technique:serve", "Serving", "Serve", "", currentlySaved = false)
            repository.cacheTutorialVideos("Serving", listOf(video("a1")))

            repository.deleteAllData()

            assertEquals(emptyList(), repository.observeAllDrills().first())
            assertEquals(emptyList(), repository.matches.observeAll().first())
            assertEquals(emptyList(), repository.observeDrillPresets().first())
            assertEquals(emptyList(), repository.observeSavedTrainingSections().first())
            assertNull(repository.loadCachedTutorialVideos("Serving"))
        } finally {
            driver.close()
        }
    }

    @Test
    fun migrationSixRebuildsBookmarksAndKeepsThemVisible() = runBlocking {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        try {
            BadmintonDatabase.Schema.create(driver)
            // Recreate the v6 layout: device-wide bookmarks with UNIQUE(sectionId), presets without an owner.
            driver.exec("DROP TABLE SavedTrainingSection")
            driver.exec(
                "CREATE TABLE SavedTrainingSection (id INTEGER NOT NULL PRIMARY KEY AUTOINCREMENT, " +
                    "sectionId TEXT NOT NULL UNIQUE, category TEXT NOT NULL, title TEXT NOT NULL, subtitle TEXT NOT NULL)"
            )
            driver.exec("DROP INDEX SavedDrillPreset_owner")
            driver.exec("DROP TABLE SavedDrillPreset")
            driver.exec(
                "CREATE TABLE SavedDrillPreset (id INTEGER NOT NULL PRIMARY KEY AUTOINCREMENT, name TEXT NOT NULL, " +
                    "goalMode TEXT NOT NULL, targetReps INTEGER NOT NULL, targetDurationSeconds INTEGER NOT NULL, " +
                    "totalSets INTEGER NOT NULL, intervalSeconds REAL NOT NULL, directionsCsv TEXT NOT NULL, " +
                    "fakeCuesEnabled INTEGER NOT NULL, fakeDurationMs INTEGER NOT NULL, fakeVarianceEnabled INTEGER NOT NULL, " +
                    "fakeVarianceMs INTEGER NOT NULL, movementVarianceEnabled INTEGER NOT NULL, movementVarianceSeconds REAL NOT NULL)"
            )
            driver.exec("INSERT INTO SavedTrainingSection (sectionId, category, title, subtitle) VALUES ('technique:serve', 'Serving', 'Serve', '')")
            driver.exec(
                "INSERT INTO SavedDrillPreset (name, goalMode, targetReps, targetDurationSeconds, totalSets, intervalSeconds, " +
                    "directionsCsv, fakeCuesEnabled, fakeDurationMs, fakeVarianceEnabled, fakeVarianceMs, " +
                    "movementVarianceEnabled, movementVarianceSeconds) VALUES ('Old preset', 'Rep Limit', 20, 120, 1, 2.0, '', 0, 0, 0, 0, 0, 0.0)"
            )

            // Up to 9 only: MatchRecord from create() already has 9.sqm's editedAtMillis.
            BadmintonDatabase.Schema.migrate(driver, 6, 9)

            val repository = DrillHistoryRepository(driver)
            assertEquals(listOf("technique:serve"), repository.observeSavedTrainingSections().first().map { it.sectionId })
            assertEquals(listOf("Old preset"), repository.observeDrillPresets().first().map { it.name })
            // Re-saving the same section after the rebuild doesn't duplicate it.
            repository.toggleSavedTrainingSection("technique:serve", "Serving", "Serve", "", currentlySaved = false)
            assertEquals(1, repository.observeSavedTrainingSections().first().size)
        } finally {
            driver.close()
        }
    }

    @Test
    fun inMemoryDatabaseStoresAndReturnsCompletedDrills() = runBlocking {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        try {
            BadmintonDatabase.Schema.create(driver)
            val repository = DrillHistoryRepository(driver)

            repository.logCompletedDrill(
                goalMode = "Rep Limit",
                totalSets = 3,
                totalReps = 36,
                paceSeconds = 1.5f,
                zonesCount = 6
            )

            val sessions = repository.observeAllDrills().first()
            assertEquals(1, sessions.size)
            assertEquals("Rep Limit", sessions.single().goalMode)
            assertEquals(3L, sessions.single().totalSets)
            assertEquals(36L, sessions.single().totalReps)
            assertEquals(1L, repository.observeTotalSessions().first())
            assertEquals(36L, repository.observeLifetimeReps().first())
        } finally {
            driver.close()
        }
    }

    @Test
    fun detailedSessionPersistsMovementMetricsAndMapsToDetail() = runBlocking {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        try {
            BadmintonDatabase.Schema.create(driver)
            val repository = DrillHistoryRepository(driver)
            repository.logCompletedDrill(
                goalMode = DrillGoalMode.REPS.displayName,
                totalSets = 2,
                totalReps = 40,
                paceSeconds = 1.5f,
                zonesCount = 2,
                extras = SessionExtras(
                    activeSeconds = 120,
                    targetReps = 20,
                    targetDurationSeconds = 120,
                    directions = setOf(CourtDirection.BACK_RIGHT, CourtDirection.FRONT_LEFT),
                    fakeCuesEnabled = true,
                    sensorActive = true,
                    movementPulses = 50,
                    speed = MovementSpeedSummary(
                        moves = 3,
                        averageMs = 2.4f,
                        topMs = 3.1f,
                        perDirection = listOf(DirectionSpeed(CourtDirection.FRONT_LEFT, 3, 2.4f, 3.1f))
                    )
                )
            )

            val row = repository.observeAllDrills().first().single()
            val detail = repository.observeSessionDetail(row.id).first()!!
            assertTrue(detail.hasDetails)
            assertEquals(120L, detail.activeSeconds)
            assertEquals(50, detail.movementPulses)
            assertEquals(25f, detail.movesPerMinute)
            assertEquals(3, detail.measuredMoves)
            assertEquals(2.4f, detail.averageSpeedMs!!, 0.001f)
            assertEquals(listOf(CourtDirection.FRONT_LEFT, CourtDirection.BACK_RIGHT), detail.directions)
            assertEquals(CourtDirection.FRONT_LEFT, detail.perDirection.single().direction)
            assertNull(repository.observeSessionDetail(row.id + 99).first(), "missing id maps to null")
        } finally {
            driver.close()
        }
    }

    @Test
    fun noSensorOrEmptySpeedSavesWithoutSpeedFigures() = runBlocking {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        try {
            BadmintonDatabase.Schema.create(driver)
            val repository = DrillHistoryRepository(driver)
            repository.logCompletedDrill(
                goalMode = DrillGoalMode.CONTINUOUS.displayName, totalSets = 1, totalReps = 3,
                paceSeconds = 2f, zonesCount = 6,
                extras = SessionExtras(
                    activeSeconds = 4, targetReps = 0, targetDurationSeconds = 0,
                    directions = CourtDirection.ALL, fakeCuesEnabled = false, sensorActive = false,
                    movementPulses = 0, speed = MovementSpeedSummary(0, 0f, 0f, emptyList())
                )
            )
            val detail = repository.observeSessionDetail(repository.observeAllDrills().first().single().id).first()!!
            assertEquals(false, detail.sensorActive)
            assertNull(detail.averageSpeedMs)
            assertNull(detail.movesPerMinute)
            assertEquals(0, detail.measuredMoves)
        } finally {
            driver.close()
        }
    }

    @Test
    fun migrationFromVersion3KeepsOldSessionsAsSummaryOnly() = runBlocking {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        try {
            // The DrillHistory table exactly as it existed at schema version 3.
            driver.execute(
                null,
                """
                CREATE TABLE DrillHistory (
                    id INTEGER NOT NULL PRIMARY KEY AUTOINCREMENT,
                    completedAtMillis INTEGER NOT NULL,
                    goalMode TEXT NOT NULL,
                    totalSets INTEGER NOT NULL,
                    totalReps INTEGER NOT NULL,
                    paceSeconds REAL NOT NULL,
                    zonesCount INTEGER NOT NULL
                )
                """.trimIndent(),
                0
            )
            // Tables from 1.sqm that every real v3 database already had.
            driver.execute(
                null,
                "CREATE TABLE SavedDrillPreset (id INTEGER NOT NULL PRIMARY KEY AUTOINCREMENT, name TEXT NOT NULL, " +
                    "goalMode TEXT NOT NULL, targetReps INTEGER NOT NULL, targetDurationSeconds INTEGER NOT NULL, " +
                    "totalSets INTEGER NOT NULL, intervalSeconds REAL NOT NULL, directionsCsv TEXT NOT NULL, " +
                    "fakeCuesEnabled INTEGER NOT NULL, fakeDurationMs INTEGER NOT NULL, fakeVarianceEnabled INTEGER NOT NULL, " +
                    "fakeVarianceMs INTEGER NOT NULL, movementVarianceEnabled INTEGER NOT NULL, movementVarianceSeconds REAL NOT NULL)",
                0
            )
            driver.execute(
                null,
                "CREATE TABLE SavedTrainingSection (id INTEGER NOT NULL PRIMARY KEY AUTOINCREMENT, " +
                    "sectionId TEXT NOT NULL UNIQUE, category TEXT NOT NULL, title TEXT NOT NULL, subtitle TEXT NOT NULL)",
                0
            )
            driver.execute(
                null,
                "CREATE TABLE CachedTutorialVideo (category TEXT NOT NULL, videoId TEXT NOT NULL, title TEXT NOT NULL, " +
                    "description TEXT NOT NULL, thumbnailUrl TEXT NOT NULL, cachedAtMillis INTEGER NOT NULL, " +
                    "position INTEGER NOT NULL, PRIMARY KEY (category, videoId))",
                0
            )
            driver.execute(
                null,
                "INSERT INTO DrillHistory (completedAtMillis, goalMode, totalSets, totalReps, paceSeconds, zonesCount) " +
                    "VALUES (1000, 'Rep Limit', 1, 12, 2.0, 4)",
                0
            )
            assertEquals(13L, BadmintonDatabase.Schema.version)
            // Runs 3.sqm (session details), 4.sqm (match history), 5-7.sqm (old per-account columns),
            // 8.sqm (everything to the local profile), 9.sqm (match edits), 10.sqm (drill patterns) and
            // 11.sqm (reaction times) in order; the old session stays visible.
            BadmintonDatabase.Schema.migrate(driver, 3, BadmintonDatabase.Schema.version)
            assertEquals(emptyList(), DrillHistoryRepository(driver).matches.observeAll().first(), "MatchRecord table created")

            val repository = DrillHistoryRepository(driver)
            val old = repository.observeAllDrills().first().single()
            val detail = repository.observeSessionDetail(old.id).first()!!
            assertFalse(detail.hasDetails)
            assertEquals(12, detail.totalReps)
            assertNull(detail.activeSeconds)
        } finally {
            driver.close()
        }
    }

    @Test
    fun matchHistorySavesUpdatesAndContinuesOneRecord() = runBlocking {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        try {
            BadmintonDatabase.Schema.create(driver)
            val matches = DrillHistoryRepository(driver).matches
            val names = PlayerNames().withName(0, "Lin").withName(2, "Chen")
            val config = ScoreConfig(targetPoints = 7, bestOf = 3)
            fun win(s: MatchScore, side: Side) = (1..7).fold(s) { acc, _ -> ScoreRules.addPoint(acc, side) }

            // No completed sets yet: nothing stored.
            assertNull(matches.save(null, ScoreRules.addPoint(MatchScore(config = config), Side.A), names))

            var score = win(MatchScore(config = config), Side.A)
            val id = matches.save(null, score, names, nowMillis = 1_000)!!
            assertEquals(false, matches.load(id)!!.completed)

            score = win(score, Side.A) // 2-0, match over
            assertEquals(id, matches.save(id, score, names, nowMillis = 2_000), "same record updated, not duplicated")
            var stored = matches.load(id)!!
            assertTrue(stored.completed)
            assertEquals(listOf(FinishedSet(7, 0), FinishedSet(7, 0)), stored.sets)
            assertEquals("Lin", stored.label(Side.A))
            assertEquals(7, stored.config.targetPoints)

            // Continue: reopen from history and add a set won by Chen.
            score = win(ScoreRules.continueMatch(stored.toMatchScore()), Side.B)
            assertEquals(id, matches.save(id, score, names, nowMillis = 3_000))
            stored = matches.load(id)!!
            assertEquals(3, stored.sets.size)
            assertEquals(2, stored.setsA)
            assertEquals(1, stored.setsB)
            assertEquals(Side.A, stored.winner)
            assertEquals(1, matches.observeAll().first().size)

            val h2h = HeadToHead.summarize(matches.observeAll().first()).single()
            assertEquals(3, h2h.setsWonX + h2h.setsWonY)

            // Undo back to zero sets removes the record.
            assertNull(matches.save(id, MatchScore(config = config), names))
            assertNull(matches.load(id))

            // A record deleted elsewhere is re-created rather than lost.
            val recreated = matches.save(id, win(MatchScore(config = config), Side.B), names)
            assertTrue(recreated != null && matches.load(recreated) != null)
        } finally {
            driver.close()
        }
    }

    @Test
    fun inMemoryDatabaseCanClearCompletedDrillHistory() = runBlocking {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        try {
            BadmintonDatabase.Schema.create(driver)
            val repository = DrillHistoryRepository(driver)
            repository.logCompletedDrill(
                goalMode = "Time Limit",
                totalSets = 1,
                totalReps = 20,
                paceSeconds = 2f,
                zonesCount = 4
            )

            repository.clearHistory()

            assertEquals(emptyList(), repository.observeAllDrills().first())
            assertEquals(0L, repository.observeTotalSessions().first())
        } finally {
            driver.close()
        }
    }
}
