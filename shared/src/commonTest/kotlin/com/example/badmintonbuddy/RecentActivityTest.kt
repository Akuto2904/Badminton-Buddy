package com.example.badmintonbuddy

import com.example.badmintonbuddy.db.DrillHistory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class RecentActivityTest {
    private fun drill(id: Long, at: Long, detailed: Boolean = true) = DrillHistory(
        id = id, completedAtMillis = at, goalMode = "Rep Limit", totalSets = 2, totalReps = 40,
        paceSeconds = 1.5, zonesCount = 6,
        detailVersion = if (detailed) 1 else 0, activeSeconds = if (detailed) 125 else 0,
        targetReps = 20, targetDurationSeconds = 0, directionsCsv = "", fakeCuesEnabled = 0,
        sensorActive = if (detailed) 1 else 0, movementPulses = if (detailed) 50 else 0, measuredMoves = 0,
        averageSpeedMs = if (detailed) 2.4 else null, topSpeedMs = null, directionSpeeds = "",
        ownerEmail = "local",
        reactionMedianMs = null, reactionBestMs = null, reactionValid = null, reactionAnticipated = null,
        reactionMissed = null, directionReactions = null, fakesShown = null, fakesFooled = null
    )

    private fun match(id: Long, updated: Long, sets: List<FinishedSet> = listOf(FinishedSet(21, 17)), completed: Boolean = true) =
        SavedMatch(
            id = id, createdAtMillis = updated, updatedAtMillis = updated, config = ScoreConfig(),
            names = PlayerNames().withName(0, "Lin").withName(2, "Chen"), sets = sets, completed = completed
        )

    @Test
    fun mergesDrillsAndMatchesNewestFirstWithLimit() {
        val merged = RecentActivity.merge(
            drills = listOf(drill(1, at = 100), drill(2, at = 300)),
            matches = listOf(match(10, updated = 200), match(11, updated = 400), match(12, updated = 500, sets = emptyList())),
            limit = 3
        )
        assertEquals(listOf(400L, 300L, 200L), merged.map { it.timestampMillis })
        assertTrue(merged[0] is RecentActivity.Match)
        assertTrue(merged[1] is RecentActivity.Drill)
        assertEquals(emptyList(), RecentActivity.merge(emptyList(), emptyList()))
        assertEquals(emptyList(), RecentActivity.merge(listOf(drill(1, 1)), emptyList(), limit = -2))
    }

    @Test
    fun aMatchLeadsWithTheResult() {
        val m = match(1, 1, sets = listOf(FinishedSet(21, 17), FinishedSet(19, 21), FinishedSet(21, 15)))
        assertEquals("Lin 2–1 Chen", RecentActivity.matchTitle(m))
        assertEquals("Singles • 21–17 19–21 21–15", RecentActivity.matchDetail(m))
        assertEquals("Lin 1–0 Chen (in progress)", RecentActivity.matchTitle(match(2, 1, completed = false)))
    }

    @Test
    fun aDrillShowsOnlyWhatWasRecorded() {
        val detailed = TrainingSessionDetail.from(drill(1, 1))
        assertEquals("40 reps in 2 sets", RecentActivity.drillTitle(detailed))
        assertEquals("2m 05s • 2.4 m/s average", RecentActivity.drillDetail(detailed))
        assertEquals("1 rep", RecentActivity.drillTitle(detailed.copy(totalReps = 1, totalSets = 1)))

        val legacy = TrainingSessionDetail.from(drill(2, 1, detailed = false))
        assertEquals("1.5 s per move", RecentActivity.drillDetail(legacy))
    }
}
