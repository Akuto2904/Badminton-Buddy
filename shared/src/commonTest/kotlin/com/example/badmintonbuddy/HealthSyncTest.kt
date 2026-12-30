package com.example.badmintonbuddy

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest

class HealthSyncTest {
    /** Behaves like Health Connect: one record per ID, and an older version never replaces a newer one. */
    private class FakeGateway : HealthGateway {
        var allowed = true
        /** Fail after this many workouts have been stored in total. */
        var failAfter = Int.MAX_VALUE
        var failDeletes = false
        var upserts = 0
        val records = mutableMapOf<String, HealthWorkout>()

        override suspend fun canWrite() = allowed
        override suspend fun upsert(workouts: List<HealthWorkout>) {
            upserts += workouts.size
            workouts.forEach { new ->
                val old = records[new.clientRecordId]
                if (old == null || new.clientRecordVersion >= old.clientRecordVersion) records[new.clientRecordId] = new
            }
            if (upserts > failAfter) error("connection lost")
        }
        override suspend fun delete(clientRecordId: String) {
            if (failDeletes) error("connection lost")
            records.remove(clientRecordId)
        }
    }

    private class MemoryStorage(var value: String? = null) : HealthStateStorage {
        override fun read() = value
        override fun write(value: String) { this.value = value }
    }

    private val gateway = FakeGateway()
    private val storage = MemoryStorage()
    private var drills = listOf<TrainingSessionDetail>()
    private var matches = listOf<SavedMatch>()
    private var clock = DONE

    private fun newSync() = HealthSync(
        storage, gateway, { HealthSource(drills, matches) }, now = { clock }, tz = UtcOffsetAt.fixed(0)
    )

    @Test
    fun offByDefaultAndNothingIsWritten() = runTest {
        drills = listOf(testDrill(DONE + 1))
        val sync = newSync()
        assertFalse(sync.state.value.enabled)
        assertEquals(HealthSyncResult.Done(0, 0), sync.sync())
        assertTrue(gateway.records.isEmpty())
    }

    @Test
    fun turningItOnCoversNewWorkoutsOnly() = runTest {
        val sync = newSync()
        sync.setEnabled(true)
        drills = listOf(testDrill(DONE - MINUTE), testDrill(DONE + MINUTE))
        matches = listOf(testMatch(DONE + 2 * MINUTE), testMatch(DONE + 3 * MINUTE, completed = false))
        assertEquals(HealthSyncResult.Done(2, 0), sync.sync())
        assertEquals(setOf("drill-${DONE + MINUTE}", "match-${DONE + 2 * MINUTE}"), gateway.records.keys)
    }

    @Test
    fun repeatedAndRetriedSyncsNeverDuplicate() = runTest {
        val sync = newSync()
        sync.setEnabled(true)
        drills = listOf(testDrill(DONE + 1), testDrill(DONE + MINUTE))
        // Stored, but the answer is lost: the app can't know it worked.
        gateway.failAfter = 0
        assertIs<HealthSyncResult.Failed>(sync.sync())
        assertTrue(sync.state.value.exported.isEmpty())
        gateway.failAfter = Int.MAX_VALUE
        assertEquals(HealthSyncResult.Done(2, 0), sync.sync())
        assertEquals(2, gateway.records.size)
        // Up to date: nothing is sent again, also after a restart.
        assertEquals(HealthSyncResult.Done(0, 0), sync.sync())
        assertEquals(HealthSyncResult.Done(0, 0), newSync().sync())
        assertEquals(2, gateway.records.size)
    }

    @Test
    fun aRecordedTimeReplacesAnEstimateInPlace() = runTest {
        val sync = newSync()
        sync.setEnabled(true)
        matches = listOf(testMatch(DONE + MINUTE))
        sync.sync()
        assertTrue(gateway.records.values.single().timesEstimated)
        sync.recordMatch(DONE + MINUTE, PlaySpan(DONE - 9 * MINUTE, DONE + MINUTE))
        assertEquals(HealthSyncResult.Done(1, 0), sync.sync())
        assertEquals(DONE - 9 * MINUTE, gateway.records.values.single().startMillis)
    }

    @Test
    fun deletingFromTheAppDeletesTheRecordsEvenWithTheSwitchOff() = runTest {
        val sync = newSync()
        sync.setEnabled(true)
        val match = testMatch(DONE + MINUTE, games = 3)
        val drill = testDrill(DONE + 5)
        matches = listOf(match)
        drills = listOf(drill)
        sync.recordMatch(match.createdAtMillis, PlaySpan(DONE, DONE + MINUTE))
        sync.recordMatch(match.createdAtMillis, PlaySpan(DONE + 300 * MINUTE, DONE + 310 * MINUTE))
        assertEquals(HealthSyncResult.Done(3, 0), sync.sync())
        sync.setEnabled(false)
        matches = emptyList()
        gateway.failDeletes = true
        assertIs<HealthSyncResult.Failed>(sync.sync())
        assertEquals(3, gateway.records.size)
        gateway.failDeletes = false
        assertEquals(HealthSyncResult.Done(0, 2), sync.sync())
        assertEquals(setOf("drill-${DONE + 5}"), gateway.records.keys)
    }

    @Test
    fun aMatchReopenedForAnotherSetKeepsItsRecord() = runTest {
        val sync = newSync()
        sync.setEnabled(true)
        matches = listOf(testMatch(DONE + 1))
        sync.sync()
        matches = listOf(testMatch(DONE + 1, completed = false))
        assertEquals(HealthSyncResult.Done(0, 0), sync.sync())
        assertEquals(1, gateway.records.size)
    }

    @Test
    fun backfillAddsThirtyDaysOnceAndPutsBackRemovedRecords() = runTest {
        val sync = newSync()
        assertEquals(HealthSyncResult.NotAllowed, sync.backfill())
        val day = LocalDays.DAY_MILLIS
        drills = listOf(testDrill(DONE - 31 * day), testDrill(DONE - 29 * day), testDrill(DONE - day))
        sync.setEnabled(true)
        gateway.allowed = false
        assertEquals(HealthSyncResult.NotAllowed, sync.backfill())
        assertFalse(sync.state.value.backfilled)
        gateway.allowed = true
        assertEquals(HealthSyncResult.Done(2, 0), sync.backfill())
        assertTrue(sync.state.value.backfilled)
        // Removed by hand in Health Connect: a plain sync leaves it alone, a new backfill puts it back.
        gateway.records.clear()
        sync.sync()
        assertTrue(gateway.records.isEmpty())
        sync.setEnabled(false)
        sync.setEnabled(true)
        assertFalse(sync.state.value.backfilled)
        assertEquals(HealthSyncResult.Done(2, 0), sync.backfill())
        assertEquals(2, gateway.records.size)
    }

    @Test
    fun resetDeletesEverythingWrittenAndTurnsItOff() = runTest {
        val sync = newSync()
        sync.setEnabled(true)
        drills = listOf(testDrill(DONE + 1))
        sync.recordDrill(PlaySpan(DONE - MINUTE, DONE + 1))
        sync.sync()
        drills = emptyList()
        gateway.allowed = false
        sync.onAppDataReset()
        assertEquals(HealthSyncState(exported = mapOf("drill-${DONE + 1}" to DONE + 1)), newSync().state.value)
        // Permission given back: the leftover record goes.
        gateway.allowed = true
        assertEquals(HealthSyncResult.Done(0, 1), sync.sync())
        assertTrue(gateway.records.isEmpty())
        assertEquals(HealthSyncState(), newSync().state.value)
    }
}
