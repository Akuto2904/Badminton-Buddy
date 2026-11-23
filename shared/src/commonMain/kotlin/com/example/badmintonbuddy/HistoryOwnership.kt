package com.example.badmintonbuddy

import com.example.badmintonbuddy.db.BadmintonDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Which account owns history right now.
 *
 * @property currentOwner Normalized email of the signed-in account; null while signed out, in which
 *   case history reads are empty and writes are dropped.
 * @property legacyOwner Account that inherits rows saved before history was per-account.
 */
class HistoryOwnership(
    val currentOwner: StateFlow<String?>,
    val legacyOwner: () -> String?
) {
    companion object {
        /** Ownership driven by the app's signed-in local account. */
        fun fromLocalAuth(): HistoryOwnership = HistoryOwnership(
            currentOwner = LocalAuthRepository.currentEmail,
            legacyOwner = { LocalAuthRepository.legacyHistoryOwner }
        )
    }
}

/**
 * Applies [HistoryOwnership] to the per-account tables (history, presets, bookmarks): every read is
 * scoped to the current owner and switches automatically when the signed-in account changes.
 */
internal class HistoryOwnerScope(
    private val database: BadmintonDatabase,
    private val ownership: HistoryOwnership
) {
    private val claimMutex = Mutex()
    private val checked = mutableSetOf<String>()

    /** The signed-in owner (with any legacy rows claimed), or null when signed out. */
    suspend fun currentOwner(): String? = ownership.currentOwner.value?.also { ensureClaimed(it) }

    /** Re-subscribes [query] for each owner; emits [empty] while signed out. */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun <T> scoped(empty: T, query: (owner: String) -> Flow<T>): Flow<T> =
        ownership.currentOwner.flatMapLatest { owner ->
            if (owner == null) {
                flowOf(empty)
            } else {
                flow {
                    ensureClaimed(owner)
                    emitAll(query(owner))
                }
            }
        }

    /** Assigns pre-per-account rows (all per-account tables) to the legacy owner the first time it's seen. */
    suspend fun ensureClaimed(owner: String) {
        claimMutex.withLock {
            if (owner in checked) return
            if (owner == ownership.legacyOwner()) {
                withContext(Dispatchers.Default) {
                    database.transaction {
                        database.drillHistoryQueries.claimUnownedDrills(owner)
                        database.drillHistoryQueries.claimUnownedDrillPresets(owner)
                        database.drillHistoryQueries.claimUnownedTrainingSections(owner)
                        database.matchHistoryQueries.claimUnownedMatches(owner)
                    }
                }
            }
            checked += owner
        }
    }
}
