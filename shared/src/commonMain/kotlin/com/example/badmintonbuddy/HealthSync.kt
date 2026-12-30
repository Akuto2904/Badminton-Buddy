package com.example.badmintonbuddy

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Where workouts are written. Android has Health Connect; tests use a fake. */
interface HealthGateway {
    /** Health Connect is there and the write permission is granted right now. */
    suspend fun canWrite(): Boolean

    /** Adds the workouts, replacing any with the same record ID and an equal or lower version. */
    suspend fun upsert(workouts: List<HealthWorkout>)

    suspend fun delete(clientRecordId: String)
}

/** Storage for [HealthSyncState]: on this phone only, never in a backup. */
interface HealthStateStorage {
    fun read(): String?
    fun write(value: String)
}

/** The history as workouts: a training plan session is one, and its drills aren't in [drills]. */
class HealthSource(val drills: List<TrainingSessionDetail>, val matches: List<SavedMatch>, val plans: List<PlanWorkout> = emptyList()) {
    companion object {
        /**
         * Drills of a session that is still being played ([playingSince]) wait until it is over, so they aren't
         * first written one by one.
         */
        fun of(
            drills: List<TrainingSessionDetail>, matches: List<SavedMatch>, sessions: List<PlayedPlanSession>, playingSince: Long?
        ): HealthSource {
            val entries = PlanWorkouts.group(drills.filter { playingSince == null || it.completedAtMillis < playingSince }, sessions)
            return HealthSource(
                entries.filterIsInstance<RecentActivity.Drill>().map { it.session }, matches,
                entries.filterIsInstance<RecentActivity.Plan>().map { it.workout }
            )
        }
    }
}

@Serializable
data class HealthSyncState(
    val enabled: Boolean = false,
    /** Workouts that ended before this aren't written: when the switch was turned on, or 30 days before. */
    val exportFromMillis: Long = Long.MAX_VALUE,
    /** "Add my last 30 days" has been used since the switch was turned on. */
    val backfilled: Boolean = false,
    /** Record ID → version of everything this phone wrote and hasn't deleted. */
    val exported: Map<String, Long> = emptyMap(),
    /** Observed drill times. */
    val drillSpans: List<PlaySpan> = emptyList(),
    /** Observed play times by the match's creation time, one per sitting. */
    val matchSpans: Map<Long, List<PlaySpan>> = emptyMap()
)

sealed interface HealthSyncResult {
    data class Done(val written: Int, val deleted: Int) : HealthSyncResult
    /** The permission was refused or taken away, or Health Connect was removed. */
    data object NotAllowed : HealthSyncResult
    /** Worth trying again; what did get through is remembered. */
    data class Failed(val reason: String) : HealthSyncResult
}

/**
 * Keeps Health Connect matching the app's history. Every [sync] compares the database with what was
 * already written, so a missed or failed write is picked up next time, and anything deleted from the
 * app is deleted from Health Connect. Nothing is ever read back. Use it from the main thread only.
 */
class HealthSync(
    private val storage: HealthStateStorage,
    private val gateway: HealthGateway,
    /** Null while the database isn't open. */
    private val load: suspend () -> HealthSource?,
    private val now: () -> Long = ::currentTimeMillis,
    private val tz: UtcOffsetAt = UtcOffsetAt.device
) {
    private val _state = MutableStateFlow(decode(storage.read()))
    val state: StateFlow<HealthSyncState> = _state.asStateFlow()

    private val mutex = Mutex()

    private fun change(edit: (HealthSyncState) -> HealthSyncState) {
        val next = edit(_state.value)
        if (next == _state.value) return
        _state.value = next
        storage.write(json.encodeToString(next))
    }

    /** Turning it on covers workouts finished from now on. Turning it off keeps what was already written. */
    fun setEnabled(enabled: Boolean) {
        if (enabled == _state.value.enabled) return
        change {
            it.copy(enabled = enabled, exportFromMillis = if (enabled) now() else Long.MAX_VALUE, backfilled = false)
        }
    }

    /** "Add my last 30 days". Rewrites those already sent too, in case they were removed in Health Connect. */
    suspend fun backfill(): HealthSyncResult {
        if (!_state.value.enabled) return HealthSyncResult.NotAllowed
        val from = now() - BACKFILL_MILLIS
        val result = sync(from = minOf(from, _state.value.exportFromMillis), rewrite = true)
        if (result is HealthSyncResult.Done) {
            change { it.copy(backfilled = true, exportFromMillis = minOf(from, it.exportFromMillis)) }
        }
        return result
    }

    /** Notes when a drill ran. Kept even while the switch is off, so a later backfill has real times. */
    fun recordDrill(span: PlaySpan) = change {
        it.copy(drillSpans = it.drillSpans.filter(::isRecent) + span)
    }

    fun recordMatch(createdAtMillis: Long, span: PlaySpan) = change { state ->
        val spans = HealthWorkouts.addSpan(state.matchSpans[createdAtMillis].orEmpty(), span)
        val recent = state.matchSpans.filterValues { it.any(::isRecent) }
        state.copy(matchSpans = recent + (createdAtMillis to spans))
    }

    private fun isRecent(span: PlaySpan) = span.end >= now() - KEEP_SPANS_MILLIS

    suspend fun sync(): HealthSyncResult = sync(from = null, rewrite = false)

    private suspend fun sync(from: Long?, rewrite: Boolean): HealthSyncResult = mutex.withLock {
        val before = _state.value
        if (!before.enabled && before.exported.isEmpty()) return HealthSyncResult.Done(0, 0)
        try {
            if (!gateway.canWrite()) return HealthSyncResult.NotAllowed
            val source = load() ?: return HealthSyncResult.Failed("The database isn't open")
            // The switch may have been turned off while loading.
            val state = _state.value
            val writes = if (state.enabled) pendingWrites(source, state, from ?: state.exportFromMillis, rewrite) else emptyList()
            writes.chunked(MAX_RECORDS_PER_CALL).forEach { batch ->
                gateway.upsert(batch)
                change { s -> s.copy(exported = s.exported + batch.associate { it.clientRecordId to it.clientRecordVersion }) }
            }

            val existing = source.drills.map { HealthWorkouts.drillRecordId(it.completedAtMillis) } +
                source.matches.map { HealthWorkouts.matchRecordId(it.createdAtMillis) } +
                source.plans.map { HealthWorkouts.planRecordId(it.played.log.finishedAtMillis) }
            val existingIds = existing.toSet()
            val deletes = state.exported.keys.filter { HealthWorkouts.sourceId(it) !in existingIds }
            deletes.forEach { id ->
                gateway.delete(id)
                change { it.copy(exported = it.exported - id) }
            }
            HealthSyncResult.Done(writes.size, deletes.size)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            HealthSyncResult.Failed(error.toString())
        }
    }

    private fun pendingWrites(source: HealthSource, state: HealthSyncState, from: Long, rewrite: Boolean): List<HealthWorkout> {
        val workouts = source.drills.map { HealthWorkouts.fromDrill(it, state.drillSpans, tz) } +
            source.plans.map { HealthWorkouts.fromPlan(it, state.drillSpans, tz) } +
            source.matches.flatMap { HealthWorkouts.fromMatch(it, state.matchSpans[it.createdAtMillis].orEmpty(), tz) }
        return workouts.filter { workout ->
            val sent = state.exported[workout.clientRecordId]
            workout.endMillis >= from && (rewrite || sent == null || sent < workout.clientRecordVersion)
        }
    }

    /**
     * "Reset all app data": deletes every record this app wrote (the history is already empty), then turns
     * the switch off and forgets the play times. Records that can't be deleted now are tried again later.
     */
    suspend fun onAppDataReset() {
        sync()
        change { HealthSyncState(exported = it.exported) }
    }

    companion object {
        const val BACKFILL_MILLIS = 30L * LocalDays.DAY_MILLIS
        private const val KEEP_SPANS_MILLIS = 60L * LocalDays.DAY_MILLIS
        /** Health Connect accepts at most 1,000 records in one call. */
        private const val MAX_RECORDS_PER_CALL = 500

        private val json = Json { ignoreUnknownKeys = true }

        private fun decode(stored: String?): HealthSyncState =
            stored?.let { runCatching { json.decodeFromString<HealthSyncState>(it) }.getOrNull() } ?: HealthSyncState()
    }
}

/** The app's Health Connect export; null where there is none (iOS, Android 8 and below). */
object HealthExport {
    var sync: HealthSync? = null
        internal set
}
