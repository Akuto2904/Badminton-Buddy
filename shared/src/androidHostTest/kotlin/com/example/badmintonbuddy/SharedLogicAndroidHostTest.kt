package com.example.badmintonbuddy

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.example.badmintonbuddy.db.BadmintonDatabase
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SharedLogicAndroidHostTest {
    private companion object {
        const val ANA = "ana@club.com"
        const val BEN = "ben@club.com"
    }

    /** Fixed signed-in account; [ANA] is the device's original account (inherits legacy rows). */
    private fun signedInAs(email: String?) = HistoryOwnership(MutableStateFlow(email), legacyOwner = { ANA })

    private fun win(score: MatchScore, side: Side) = (1..7).fold(score) { acc, _ -> ScoreRules.addPoint(acc, side) }

    @Test
    fun historyIsLockedToTheAccountThatPerformedIt() = runBlocking {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        try {
            BadmintonDatabase.Schema.create(driver)
            val owner = MutableStateFlow<String?>(ANA)
            val repository = DrillHistoryRepository(driver, HistoryOwnership(owner, legacyOwner = { ANA }))
            val config = ScoreConfig(targetPoints = 7, bestOf = 3)
            val names = PlayerNames().withName(0, "Ana")

            repository.logCompletedDrill("Rep Limit", totalSets = 2, totalReps = 30, paceSeconds = 1.5f, zonesCount = 4)
            val anaDrillId = repository.observeAllDrills().first().single().id
            val anaMatchId = repository.matches.save(null, win(MatchScore(config = config), Side.A), names)!!

            // Ben signs in on the same device: none of Ana's history is visible or reachable by id.
            owner.value = BEN
            assertEquals(emptyList(), repository.observeAllDrills().first())
            assertEquals(0L, repository.observeTotalSessions().first())
            assertEquals(0L, repository.observeLifetimeReps().first())
            assertNull(repository.observeSessionDetail(anaDrillId).first())
            assertEquals(emptyList(), repository.matches.observeAll().first())
            assertNull(repository.matches.load(anaMatchId))
            assertNull(repository.matches.observe(anaMatchId).first())

            // Ben can't modify or delete Ana's records, even with her ids.
            val benMatchId = repository.matches.save(anaMatchId, win(MatchScore(config = config), Side.B), names)!!
            assertNotEquals(anaMatchId, benMatchId)
            repository.matches.delete(anaMatchId)
            repository.logCompletedDrill("Time Limit", totalSets = 1, totalReps = 10, paceSeconds = 2f, zonesCount = 2)
            repository.clearHistory()
            assertEquals(emptyList(), repository.observeAllDrills().first())
            assertEquals(listOf(benMatchId), repository.matches.observeAll().first().map { it.id })

            // Ana's history is intact when she signs back in.
            owner.value = ANA
            assertEquals(listOf(anaDrillId), repository.observeAllDrills().first().map { it.id })
            assertEquals(30L, repository.observeLifetimeReps().first())
            val anaMatch = repository.matches.load(anaMatchId)!!
            assertEquals(listOf(FinishedSet(7, 0)), anaMatch.sets, "Ben's save did not overwrite it")
            assertEquals(listOf(anaMatchId), repository.matches.observeAll().first().map { it.id })

            // Signed out: nothing is shown and nothing is saved.
            owner.value = null
            assertEquals(emptyList(), repository.observeAllDrills().first())
            assertEquals(emptyList(), repository.matches.observeAll().first())
            repository.logCompletedDrill("Rep Limit", totalSets = 1, totalReps = 5, paceSeconds = 1f, zonesCount = 1)
            assertNull(repository.matches.save(null, win(MatchScore(config = config), Side.A), names))
            owner.value = ANA
            assertEquals(1, repository.observeAllDrills().first().size)
            assertEquals(1, repository.matches.observeAll().first().size)
        } finally {
            driver.close()
        }
    }

    @Test
    fun deletingAnAccountsHistoryLeavesOtherAccountsUntouched() = runBlocking {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        try {
            BadmintonDatabase.Schema.create(driver)
            val owner = MutableStateFlow<String?>(ANA)
            val repository = DrillHistoryRepository(driver, HistoryOwnership(owner, legacyOwner = { ANA }))
            val config = ScoreConfig(targetPoints = 7, bestOf = 3)
            repository.logCompletedDrill("Rep Limit", totalSets = 1, totalReps = 12, paceSeconds = 1f, zonesCount = 2)
            repository.matches.save(null, win(MatchScore(config = config), Side.A), PlayerNames())
            owner.value = BEN
            repository.logCompletedDrill("Rep Limit", totalSets = 1, totalReps = 8, paceSeconds = 1f, zonesCount = 2)
            repository.matches.save(null, win(MatchScore(config = config), Side.B), PlayerNames())

            repository.deleteAccountData(ANA)

            assertEquals(1, repository.observeAllDrills().first().size)
            assertEquals(1, repository.matches.observeAll().first().size)
            owner.value = ANA
            assertEquals(emptyList(), repository.observeAllDrills().first())
            assertEquals(emptyList(), repository.matches.observeAll().first())
        } finally {
            driver.close()
        }
    }

    @Test
    fun bookmarksAndPresetsArePerAccount() = runBlocking {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        try {
            BadmintonDatabase.Schema.create(driver)
            val owner = MutableStateFlow<String?>(ANA)
            val repository = DrillHistoryRepository(driver, HistoryOwnership(owner, legacyOwner = { ANA }))

            repository.toggleSavedTrainingSection("technique:serve", "Serving", "Serve", "", currentlySaved = false)
            repository.saveDrillPreset("Ana's sprint", DrillConfig(targetReps = 30))
            val anaPresetId = repository.observeDrillPresets().first().single().id

            owner.value = BEN
            assertEquals(emptyList(), repository.observeSavedTrainingSections().first())
            assertEquals(emptyList(), repository.observeDrillPresets().first())
            // Ben can bookmark the same section independently, and can't remove Ana's bookmark or preset.
            repository.toggleSavedTrainingSection("technique:serve", "Serving", "Serve", "", currentlySaved = false)
            repository.deleteDrillPreset(anaPresetId)
            repository.removeSavedTrainingSection("technique:serve")
            assertEquals(emptyList(), repository.observeSavedTrainingSections().first())

            owner.value = ANA
            assertEquals(listOf("technique:serve"), repository.observeSavedTrainingSections().first().map { it.sectionId })
            assertEquals(listOf("Ana's sprint"), repository.observeDrillPresets().first().map { it.name })

            owner.value = null
            assertEquals(emptyList(), repository.observeSavedTrainingSections().first())
            repository.saveDrillPreset("ghost", DrillConfig())

            owner.value = BEN
            repository.saveDrillPreset("Ben's preset", DrillConfig())
            repository.deleteAccountData(ANA)
            assertEquals(listOf("Ben's preset"), repository.observeDrillPresets().first().map { it.name })
            owner.value = ANA
            assertEquals(emptyList(), repository.observeDrillPresets().first())
            assertEquals(emptyList(), repository.observeSavedTrainingSections().first())
        } finally {
            driver.close()
        }
    }

    @Test
    fun migrationSixRebuildsBookmarksAndHandsThemToTheOriginalAccount() = runBlocking {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        try {
            BadmintonDatabase.Schema.create(driver)
            // Recreate the v6 layout: device-wide bookmarks with UNIQUE(sectionId), presets without an owner.
            driver.execute(null, "DROP TABLE SavedTrainingSection", 0)
            driver.execute(
                null,
                "CREATE TABLE SavedTrainingSection (id INTEGER NOT NULL PRIMARY KEY AUTOINCREMENT, " +
                    "sectionId TEXT NOT NULL UNIQUE, category TEXT NOT NULL, title TEXT NOT NULL, subtitle TEXT NOT NULL)",
                0
            )
            driver.execute(null, "DROP INDEX SavedDrillPreset_owner", 0)
            driver.execute(null, "DROP TABLE SavedDrillPreset", 0)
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
                "INSERT INTO SavedTrainingSection (sectionId, category, title, subtitle) VALUES ('technique:serve', 'Serving', 'Serve', '')",
                0
            )
            driver.execute(
                null,
                "INSERT INTO SavedDrillPreset (name, goalMode, targetReps, targetDurationSeconds, totalSets, intervalSeconds, " +
                    "directionsCsv, fakeCuesEnabled, fakeDurationMs, fakeVarianceEnabled, fakeVarianceMs, " +
                    "movementVarianceEnabled, movementVarianceSeconds) VALUES ('Old preset', 'Rep Limit', 20, 120, 1, 2.0, '', 0, 0, 0, 0, 0, 0.0)",
                0
            )

            BadmintonDatabase.Schema.migrate(driver, 6, BadmintonDatabase.Schema.version)

            val owner = MutableStateFlow<String?>(BEN)
            val repository = DrillHistoryRepository(driver, HistoryOwnership(owner, legacyOwner = { ANA }))
            assertEquals(emptyList(), repository.observeSavedTrainingSections().first())
            assertEquals(emptyList(), repository.observeDrillPresets().first())
            // The rebuilt table allows the same section per account.
            repository.toggleSavedTrainingSection("technique:serve", "Serving", "Serve", "", currentlySaved = false)

            owner.value = ANA
            assertEquals(listOf("technique:serve"), repository.observeSavedTrainingSections().first().map { it.sectionId })
            assertEquals(listOf("Old preset"), repository.observeDrillPresets().first().map { it.name })
            owner.value = BEN
            assertEquals(1, repository.observeSavedTrainingSections().first().size)
        } finally {
            driver.close()
        }
    }

    private fun video(id: String) = YouTubeVideoItem(
        id = YouTubeVideoId(videoId = id),
        snippet = YouTubeVideoSnippet(title = "Video $id", description = "", thumbnails = YouTubeThumbnails())
    )

    @Test
    fun tutorialCacheIsPerAccount() = runBlocking {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        try {
            BadmintonDatabase.Schema.create(driver)
            val owner = MutableStateFlow<String?>(ANA)
            val repository = DrillHistoryRepository(driver, HistoryOwnership(owner, legacyOwner = { ANA }))
            repository.cacheTutorialVideos("Serving", listOf(video("a1"), video("a2")))

            owner.value = BEN
            assertNull(repository.loadCachedTutorialVideos("Serving"), "Ben never sees Ana's cached tutorials")
            // Ben refreshing the same category doesn't clear Ana's cache.
            repository.cacheTutorialVideos("Serving", listOf(video("b1")))
            assertEquals(listOf("b1"), repository.loadCachedTutorialVideos("Serving")!!.videos.map { it.id.videoId })

            owner.value = ANA
            assertEquals(listOf("a1", "a2"), repository.loadCachedTutorialVideos("Serving")!!.videos.map { it.id.videoId })

            owner.value = null
            assertNull(repository.loadCachedTutorialVideos("Serving"))
            repository.cacheTutorialVideos("Positioning", listOf(video("x")))

            owner.value = BEN
            repository.deleteAccountData(BEN)
            assertNull(repository.loadCachedTutorialVideos("Serving"))
            assertNull(repository.loadCachedTutorialVideos("Positioning"), "signed-out refresh wasn't stored")
            owner.value = ANA
            assertEquals(2, repository.loadCachedTutorialVideos("Serving")!!.videos.size)
        } finally {
            driver.close()
        }
    }

    @Test
    fun preAccountHistoryGoesOnlyToTheOriginalAccount() = runBlocking {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        try {
            BadmintonDatabase.Schema.create(driver)
            // A row saved before history was per-account has ownerEmail = ''.
            driver.execute(
                null,
                "INSERT INTO DrillHistory (completedAtMillis, goalMode, totalSets, totalReps, paceSeconds, zonesCount) " +
                    "VALUES (1000, 'Rep Limit', 1, 12, 2.0, 4)",
                0
            )
            val owner = MutableStateFlow<String?>(BEN)
            val repository = DrillHistoryRepository(driver, HistoryOwnership(owner, legacyOwner = { ANA }))
            assertEquals(emptyList(), repository.observeAllDrills().first(), "a newer account never inherits legacy rows")

            owner.value = ANA
            assertEquals(12L, repository.observeLifetimeReps().first())
            owner.value = BEN
            assertEquals(0L, repository.observeLifetimeReps().first())
        } finally {
            driver.close()
        }
    }
    @Test
    fun inMemoryDatabaseStoresAndReturnsCompletedDrills() = runBlocking {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        try {
            BadmintonDatabase.Schema.create(driver)
            val repository = DrillHistoryRepository(driver, signedInAs(ANA))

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
            val repository = DrillHistoryRepository(driver, signedInAs(ANA))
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
            val repository = DrillHistoryRepository(driver, signedInAs(ANA))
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
            assertEquals(8L, BadmintonDatabase.Schema.version)
            // Runs 3.sqm (session details), 4.sqm (match history) 5.sqm (per-account history), 6.sqm (presets/bookmarks) and 7.sqm (tutorial cache) in order.
            // ANA is the device's original account, so the pre-existing session is claimed by her.
            BadmintonDatabase.Schema.migrate(driver, 3, BadmintonDatabase.Schema.version)
            assertEquals(emptyList(), DrillHistoryRepository(driver, signedInAs(ANA)).matches.observeAll().first(), "MatchRecord table created")

            val repository = DrillHistoryRepository(driver, signedInAs(ANA))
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
            val matches = DrillHistoryRepository(driver, signedInAs(ANA)).matches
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
            val repository = DrillHistoryRepository(driver, signedInAs(ANA))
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
