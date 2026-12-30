package com.example.badmintonbuddy

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.example.badmintonbuddy.db.BadmintonDatabase
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Editing saved matches against a real (in-memory) SQLite database. */
class MatchEditHostTest {
    private val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)

    @AfterTest
    fun close() = driver.close()

    private fun exec(sql: String) {
        driver.execute(null, sql, 0)
    }

    private fun win(score: MatchScore, side: Side) = (1..score.config.targetPoints).fold(score) { acc, _ -> ScoreRules.addPoint(acc, side) }

    @Test
    fun upgradingFromSchema9KeepsMatchesAndMarksThemUnedited() = runBlocking {
        BadmintonDatabase.Schema.create(driver)
        // Rebuild MatchRecord exactly as schema 9 had it (no editedAtMillis).
        exec("DROP TABLE MatchRecord")
        exec(
            "CREATE TABLE MatchRecord (id INTEGER NOT NULL PRIMARY KEY AUTOINCREMENT, createdAtMillis INTEGER NOT NULL, " +
                "updatedAtMillis INTEGER NOT NULL, matchType TEXT NOT NULL, nameA1 TEXT NOT NULL, nameA2 TEXT NOT NULL, " +
                "nameB1 TEXT NOT NULL, nameB2 TEXT NOT NULL, targetPoints INTEGER NOT NULL, bestOf INTEGER NOT NULL, " +
                "winByTwo INTEGER NOT NULL, setsA INTEGER NOT NULL, setsB INTEGER NOT NULL, setScores TEXT NOT NULL, " +
                "status TEXT NOT NULL, ownerEmail TEXT NOT NULL DEFAULT '')"
        )
        exec(
            "INSERT INTO MatchRecord (createdAtMillis, updatedAtMillis, matchType, nameA1, nameA2, nameB1, nameB2, " +
                "targetPoints, bestOf, winByTwo, setsA, setsB, setScores, status, ownerEmail) VALUES " +
                "(10, 20, 'SINGLES', 'Ana', '', 'Ben', '', 21, 3, 1, 2, 0, '21-15;21-18', 'COMPLETED', 'local')"
        )

        BadmintonDatabase.Schema.migrate(driver, 9, 10)

        val matches = DrillHistoryRepository(driver).matches
        val old = matches.observeAll().first().single()
        assertNull(old.editedAtMillis)
        assertFalse(old.edited)
        assertEquals(ScoringFormat.BWF_21, old.config.format)
        assertEquals(listOf(FinishedSet(21, 15), FinishedSet(21, 18)), old.sets)

        // The upgraded row can be corrected.
        val result = matches.edit(old.id, listOf(FinishedSet(21, 15), FinishedSet(30, 29)), old.names, nowMillis = 500)
        assertIs<MatchEdit.Result.Saved>(result)
        assertEquals(500L, matches.load(old.id)!!.editedAtMillis)
    }

    @Test
    fun editingRecomputesWinnerHeadToHeadAndProgress() = runBlocking {
        BadmintonDatabase.Schema.create(driver)
        val repository = DrillHistoryRepository(driver)
        val matches = repository.matches
        val names = PlayerNames(listOf("Ana", "", "Ben", ""))
        // Ana beat Ben 2–0 twice in 3×15.
        var score = MatchScore(config = ScoreConfig.STANDARD_15)
        score = win(win(score, Side.A), Side.A)
        val first = matches.save(null, score, names, nowMillis = 1_000)!!
        matches.save(null, score, names, nowMillis = 2_000)!!
        assertEquals(2 to 0, HeadToHead.summarize(matches.observeAll().first()).single().let { it.matchesWonX to it.matchesWonY })

        // Invalid corrections are refused and change nothing.
        val tooFar = matches.edit(first, listOf(FinishedSet(15, 3), FinishedSet(22, 20)), names)
        assertEquals(listOf("Game 2: No game goes past 21 in this format."), (tooFar as MatchEdit.Result.Invalid).problems)
        val unfinished = matches.edit(first, listOf(FinishedSet(15, 3), FinishedSet(15, 14)), names)
        assertIs<MatchEdit.Result.Invalid>(unfinished)
        assertIs<MatchEdit.Result.Invalid>(matches.edit(first, listOf(FinishedSet(15, 3)), names), "games can't be removed")
        assertFalse(matches.load(first)!!.edited)

        // Ben actually won the first match: 13–15, 20–21 (at the 3×15 cap). Ben's name was mistyped too.
        val fixedNames = PlayerNames(listOf("Ana", "", "Benjamin", ""))
        val saved = matches.edit(first, listOf(FinishedSet(13, 15), FinishedSet(20, 21)), fixedNames, nowMillis = 9_000)
        assertIs<MatchEdit.Result.Saved>(saved)
        val edited = matches.load(first)!!
        assertTrue(edited.edited)
        assertEquals(Side.B, edited.winner)
        assertEquals(0 to 2, edited.setsA to edited.setsB)
        assertEquals(1_000L, edited.updatedAtMillis, "the play time is kept")
        assertEquals("Benjamin", edited.label(Side.B))

        // Head-to-head now has two pairings: Ana–Ben (1–0) and Ana–Benjamin (0–1).
        val records = HeadToHead.summarize(matches.observeAll().first()).associateBy { it.nameY }
        assertEquals(1 to 0, records.getValue("Ben").let { it.matchesWonX to it.matchesWonY })
        assertEquals(0 to 1, records.getValue("Benjamin").let { it.matchesWonX to it.matchesWonY })

        // Progress reads the corrected row.
        val progress = repository.observeProgressData(fromMillis = 0).first()
        assertEquals(Side.B, progress.matches.first { it.id == first }.winner)
    }

    @Test
    fun inProgressMatchesCantBeEdited() = runBlocking {
        BadmintonDatabase.Schema.create(driver)
        val matches = DrillHistoryRepository(driver).matches
        val oneGame = win(MatchScore(config = ScoreConfig.STANDARD_15), Side.A)
        val id = matches.save(null, oneGame, PlayerNames())!!
        val result = matches.edit(id, listOf(FinishedSet(15, 2)), PlayerNames())
        assertEquals(listOf("Only finished matches can be edited."), (result as MatchEdit.Result.Invalid).problems)
    }

    @Test
    fun editTimeTravelsInBackupsAndOldSnapshotsStillImport() = runBlocking {
        BadmintonDatabase.Schema.create(driver)
        val repository = DrillHistoryRepository(driver)
        val score = win(win(MatchScore(config = ScoreConfig.STANDARD_15), Side.A), Side.A)
        val id = repository.matches.save(null, score, PlayerNames(), nowMillis = 1_000)!!
        repository.matches.edit(id, listOf(FinishedSet(15, 13), FinishedSet(21, 20)), PlayerNames(), nowMillis = 7_000)

        val data = repository.backupSnapshot()
        assertEquals(7_000L, data.matches.single().editedAtMillis)
        val snapshot = AutoBackupSnapshot(
            formatVersion = AutoBackupFormat.FORMAT_VERSION, schemaVersion = BadmintonDatabase.Schema.version,
            counts = data.counts(videos = 0), data = data
        )
        assertEquals(5, AutoBackupFormat.FORMAT_VERSION)
        val check = AutoBackupFormat.check(
            AutoBackupFormat.encode(snapshot), AutoBackupFormat.encode(BackupSettings()), BadmintonDatabase.Schema.version
        )
        val restoredData = (check as SnapshotCheck.Valid).snapshot.data

        // Restore into a fresh database: the "Edited" mark survives.
        val other = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        try {
            BadmintonDatabase.Schema.create(other)
            val target = DrillHistoryRepository(other)
            target.applyRestore(RestorePlan(false, emptyList(), restoredData.matches, emptyList(), emptyList(), emptyList(), null))
            assertEquals(7_000L, target.matches.observeAll().first().single().editedAtMillis)
        } finally {
            other.close()
        }

        // A format-1 snapshot from before edits existed (schema 9, no editedAtMillis) still imports.
        val old = """{"formatVersion":1,"schemaVersion":9,"counts":{"matches":1},
            "data":{"matches":[{"createdAtMillis":5,"matchType":"SINGLES","targetPoints":21,"setScores":"21-3;21-4","setsA":2}]}}"""
        val oldCheck = AutoBackupFormat.check(old, "{}", BadmintonDatabase.Schema.version)
        assertNull((oldCheck as SnapshotCheck.Valid).snapshot.data.matches.single().editedAtMillis)
    }
}
