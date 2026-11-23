package com.example.badmintonbuddy

import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToList
import app.cash.sqldelight.coroutines.mapToOne
import app.cash.sqldelight.coroutines.mapToOneOrNull
import app.cash.sqldelight.db.SqlDriver
import com.example.badmintonbuddy.db.BadmintonDatabase
import com.example.badmintonbuddy.db.DrillHistory
import com.example.badmintonbuddy.db.SavedDrillPreset
import com.example.badmintonbuddy.db.SavedTrainingSection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

/**
 * App-private database access. Everything is per account (training and match history, drill
 * presets, bookmarks, the offline tutorial cache): each row records its account, and every
 * read/write is scoped to [HistoryOwnership.currentOwner].
 */
class DrillHistoryRepository private constructor(
    private val database: BadmintonDatabase,
    ownership: HistoryOwnership
) {
    constructor(driverFactory: DatabaseDriverFactory, ownership: HistoryOwnership) : this(
        BadmintonDatabase(driverFactory.createDriver()),
        ownership
    )

    constructor(driver: SqlDriver, ownership: HistoryOwnership) : this(BadmintonDatabase(driver), ownership)

    private val queries = database.drillHistoryQueries
    private val owners = HistoryOwnerScope(database, ownership)

    /** Start Match history, stored in the same app-private database and scoped the same way. */
    val matches = MatchHistoryRepository(database, owners)

    /** Saves a finished drill. Without [extras] it is stored as a summary-only (legacy-style) row. */
    suspend fun logCompletedDrill(
        goalMode: String,
        totalSets: Int,
        totalReps: Int,
        paceSeconds: Float,
        zonesCount: Int,
        extras: SessionExtras? = null,
        completedAtMillis: Long = currentTimeMillis()
    ) {
        // Nobody signed in: there is no account to attribute the session to, so nothing is saved.
        val owner = owners.currentOwner() ?: return
        withContext(Dispatchers.Default) {
            if (extras == null) {
                queries.insertDrill(
                    completedAtMillis,
                    goalMode,
                    totalSets.toLong(),
                    totalReps.toLong(),
                    paceSeconds.toDouble(),
                    zonesCount.toLong(),
                    owner
                )
                return@withContext
            }
            val speed = extras.speed?.takeIf { it.hasData }
            queries.insertDrillWithDetails(
                completedAtMillis = completedAtMillis,
                goalMode = goalMode,
                totalSets = totalSets.toLong(),
                totalReps = totalReps.toLong(),
                paceSeconds = paceSeconds.toDouble(),
                zonesCount = zonesCount.toLong(),
                detailVersion = 1L,
                activeSeconds = extras.activeSeconds.coerceAtLeast(0),
                targetReps = extras.targetReps.toLong(),
                targetDurationSeconds = extras.targetDurationSeconds.toLong(),
                directionsCsv = CourtDirection.entries.filter { it in extras.directions }.joinToString(",") { it.name },
                fakeCuesEnabled = if (extras.fakeCuesEnabled) 1L else 0L,
                sensorActive = if (extras.sensorActive) 1L else 0L,
                movementPulses = extras.movementPulses.coerceAtLeast(0).toLong(),
                measuredMoves = (speed?.moves ?: 0).toLong(),
                averageSpeedMs = speed?.averageMs?.toDouble(),
                topSpeedMs = speed?.topMs?.toDouble(),
                directionSpeeds = speed?.let { SessionMetrics.encodeDirectionSpeeds(it.perDirection) } ?: "",
                ownerEmail = owner
            )
        }
    }

    /** The signed-in account's sessions only. */
    fun observeAllDrills(): Flow<List<DrillHistory>> = owners.scoped(emptyList()) { owner ->
        queries.selectAllDrills(owner).asFlow().mapToList(Dispatchers.Default)
    }

    /**
     * Emits the session's mapped details, or null if it no longer exists (e.g. history cleared)
     * or belongs to another account.
     */
    fun observeSessionDetail(id: Long): Flow<TrainingSessionDetail?> = owners.scoped(null) { owner ->
        queries.selectDrillById(id, owner).asFlow().mapToOneOrNull(Dispatchers.Default)
            .map { row -> row?.let(TrainingSessionDetail::from) }
    }

    fun observeTotalSessions(): Flow<Long> = owners.scoped(0L) { owner ->
        queries.selectTotalSessions(owner).asFlow().mapToOne(Dispatchers.Default)
    }

    fun observeLifetimeReps(): Flow<Long> = owners.scoped(0L) { owner ->
        queries.selectTotalLifetimeReps(owner)
            .asFlow()
            .mapToOne(Dispatchers.Default)
            .map { it.totalLifetimeReps ?: 0L }
    }

    suspend fun saveDrillPreset(name: String, config: DrillConfig) {
        val owner = owners.currentOwner() ?: return
        val directionsCsv = config.selectedDirections.joinToString(",") { it.name }
        withContext(Dispatchers.Default) {
            queries.insertDrillPreset(
                name = name,
                goalMode = config.goalMode.name,
                targetReps = config.targetReps.toLong(),
                targetDurationSeconds = config.targetDurationSeconds.toLong(),
                totalSets = config.totalSets.toLong(),
                intervalSeconds = config.intervalSeconds.toDouble(),
                directionsCsv = directionsCsv,
                fakeCuesEnabled = if (config.fakeCuesEnabled) 1L else 0L,
                fakeDurationMs = config.fakeDurationMs,
                fakeVarianceEnabled = if (config.fakeVarianceEnabled) 1L else 0L,
                fakeVarianceMs = config.fakeVarianceMs,
                movementVarianceEnabled = if (config.movementVarianceEnabled) 1L else 0L,
                movementVarianceSeconds = config.movementVarianceSeconds.toDouble(),
                ownerEmail = owner
            )
        }
    }

    /** The signed-in account's saved drill presets only. */
    fun observeDrillPresets(): Flow<List<SavedDrillPreset>> = owners.scoped(emptyList()) { owner ->
        queries.selectAllDrillPresets(owner).asFlow().mapToList(Dispatchers.Default)
    }

    suspend fun deleteDrillPreset(id: Long) {
        val owner = owners.currentOwner() ?: return
        withContext(Dispatchers.Default) {
            queries.deleteDrillPresetById(id, owner)
        }
    }

    suspend fun toggleSavedTrainingSection(
        sectionId: String,
        category: String,
        title: String,
        subtitle: String,
        currentlySaved: Boolean
    ) {
        val owner = owners.currentOwner() ?: return
        withContext(Dispatchers.Default) {
            if (currentlySaved) {
                queries.removeTrainingSectionBySectionId(sectionId, owner)
            } else {
                queries.insertTrainingSection(sectionId, category, title, subtitle, owner)
            }
        }
    }

    suspend fun removeSavedTrainingSection(sectionId: String) {
        val owner = owners.currentOwner() ?: return
        withContext(Dispatchers.Default) {
            queries.removeTrainingSectionBySectionId(sectionId, owner)
        }
    }

    /** The signed-in account's bookmarks only. */
    fun observeSavedTrainingSections(): Flow<List<SavedTrainingSection>> = owners.scoped(emptyList()) { owner ->
        queries.selectAllTrainingSections(owner).asFlow().mapToList(Dispatchers.Default)
    }

    suspend fun cacheTutorialVideos(category: String, videos: List<YouTubeVideoItem>) {
        val validVideos = videos.filter { !it.id.videoId.isNullOrBlank() }
        if (validVideos.isEmpty()) return

        val owner = owners.currentOwner() ?: return
        val cachedAt = currentTimeMillis()
        withContext(Dispatchers.Default) {
            database.transaction {
                queries.clearTutorialCacheForCategory(owner, category)
                validVideos.forEachIndexed { index, video ->
                    val videoId = video.id.videoId ?: return@forEachIndexed
                    val thumbnailUrl = video.snippet.thumbnails.medium?.url
                        ?: video.snippet.thumbnails.high?.url
                        ?: ""
                    queries.insertCachedTutorialVideo(
                        category = category,
                        videoId = videoId,
                        title = video.snippet.title,
                        description = video.snippet.description,
                        thumbnailUrl = thumbnailUrl,
                        cachedAtMillis = cachedAt,
                        position = index.toLong(),
                        ownerEmail = owner
                    )
                }
            }
        }
    }

    /** The signed-in account's cached tutorials for [category]; null when signed out or not cached. */
    suspend fun loadCachedTutorialVideos(category: String): CachedTutorials? {
        val owner = owners.currentOwner() ?: return null
        return withContext(Dispatchers.Default) {
            val rows = queries.selectTutorialCacheByCategory(owner, category).executeAsList()
            if (rows.isEmpty()) {
                null
            } else {
                CachedTutorials(
                    videos = rows.map { row ->
                        YouTubeVideoItem(
                            id = YouTubeVideoId(videoId = row.videoId),
                            snippet = YouTubeVideoSnippet(
                                title = row.title,
                                description = row.description,
                                thumbnails = YouTubeThumbnails(
                                    medium = row.thumbnailUrl.takeIf(String::isNotBlank)
                                        ?.let(::YouTubeThumbnail)
                                )
                            )
                        )
                    },
                    cachedAtMillis = rows.maxOf { it.cachedAtMillis }
                )
            }
        }
    }

    /** Clears the signed-in account's training history only. */
    suspend fun clearHistory() {
        val owner = owners.currentOwner() ?: return
        withContext(Dispatchers.Default) {
            queries.deleteDrillsForOwner(owner)
        }
    }

    /**
     * Erases everything [ownerEmail] stored in the database (training and match history, presets,
     * bookmarks, tutorial cache); used when that account is deleted.
     */
    suspend fun deleteAccountData(ownerEmail: String) {
        // Claim first so legacy rows belonging to this account are erased rather than orphaned.
        owners.ensureClaimed(ownerEmail)
        withContext(Dispatchers.Default) {
            database.transaction {
                queries.deleteDrillsForOwner(ownerEmail)
                queries.deleteDrillPresetsForOwner(ownerEmail)
                queries.deleteTrainingSectionsForOwner(ownerEmail)
                queries.deleteTutorialCacheForOwner(ownerEmail)
                database.matchHistoryQueries.deleteMatchesForOwner(ownerEmail)
            }
        }
    }
}

data class CachedTutorials(
    val videos: List<YouTubeVideoItem>,
    val cachedAtMillis: Long
)

object DatabaseProvider {
    var repository: DrillHistoryRepository? = null
        private set

    fun init(driverFactory: DatabaseDriverFactory) {
        if (repository == null) {
            repository = DrillHistoryRepository(driverFactory, HistoryOwnership.fromLocalAuth())
        }
    }
}
