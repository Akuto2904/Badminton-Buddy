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
 * App-private database access: training and match history, drill presets, bookmarks and the
 * offline tutorial cache. There are no accounts; everything on the device belongs to one local
 * profile (rows are stored with ownerEmail = 'local', see migration 8.sqm).
 */
class DrillHistoryRepository private constructor(
    private val database: BadmintonDatabase
) {
    constructor(driverFactory: DatabaseDriverFactory) : this(BadmintonDatabase(driverFactory.createDriver()))

    constructor(driver: SqlDriver) : this(BadmintonDatabase(driver))

    private val queries = database.drillHistoryQueries

    /** Start Match history, stored in the same app-private database. */
    val matches = MatchHistoryRepository(database)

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
        withContext(Dispatchers.Default) {
            if (extras == null) {
                queries.insertDrill(
                    completedAtMillis,
                    goalMode,
                    totalSets.toLong(),
                    totalReps.toLong(),
                    paceSeconds.toDouble(),
                    zonesCount.toLong()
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
                directionSpeeds = speed?.let { SessionMetrics.encodeDirectionSpeeds(it.perDirection) } ?: ""
            )
        }
    }

    fun observeAllDrills(): Flow<List<DrillHistory>> =
        queries.selectAllDrills().asFlow().mapToList(Dispatchers.Default)

    /** Emits the session's mapped details, or null if it no longer exists (e.g. history cleared). */
    fun observeSessionDetail(id: Long): Flow<TrainingSessionDetail?> =
        queries.selectDrillById(id).asFlow().mapToOneOrNull(Dispatchers.Default)
            .map { row -> row?.let(TrainingSessionDetail::from) }

    fun observeTotalSessions(): Flow<Long> =
        queries.selectTotalSessions().asFlow().mapToOne(Dispatchers.Default)

    fun observeLifetimeReps(): Flow<Long> =
        queries.selectTotalLifetimeReps()
            .asFlow()
            .mapToOne(Dispatchers.Default)
            .map { it.totalLifetimeReps ?: 0L }

    suspend fun saveDrillPreset(name: String, config: DrillConfig) {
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
                movementVarianceSeconds = config.movementVarianceSeconds.toDouble()
            )
        }
    }

    fun observeDrillPresets(): Flow<List<SavedDrillPreset>> =
        queries.selectAllDrillPresets().asFlow().mapToList(Dispatchers.Default)

    suspend fun deleteDrillPreset(id: Long) {
        withContext(Dispatchers.Default) {
            queries.deleteDrillPresetById(id)
        }
    }

    suspend fun toggleSavedTrainingSection(
        sectionId: String,
        category: String,
        title: String,
        subtitle: String,
        currentlySaved: Boolean
    ) {
        withContext(Dispatchers.Default) {
            if (currentlySaved) {
                queries.removeTrainingSectionBySectionId(sectionId)
            } else {
                queries.insertTrainingSection(sectionId, category, title, subtitle)
            }
        }
    }

    suspend fun removeSavedTrainingSection(sectionId: String) {
        withContext(Dispatchers.Default) {
            queries.removeTrainingSectionBySectionId(sectionId)
        }
    }

    fun observeSavedTrainingSections(): Flow<List<SavedTrainingSection>> =
        queries.selectAllTrainingSections().asFlow().mapToList(Dispatchers.Default)

    suspend fun cacheTutorialVideos(category: String, videos: List<YouTubeVideoItem>) {
        val validVideos = videos.filter { !it.id.videoId.isNullOrBlank() }
        if (validVideos.isEmpty()) return

        val cachedAt = currentTimeMillis()
        withContext(Dispatchers.Default) {
            database.transaction {
                queries.clearTutorialCacheForCategory(category)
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
                        position = index.toLong()
                    )
                }
            }
        }
    }

    /** Cached tutorials for [category]; null when nothing is cached. */
    suspend fun loadCachedTutorialVideos(category: String): CachedTutorials? {
        return withContext(Dispatchers.Default) {
            val rows = queries.selectTutorialCacheByCategory(category).executeAsList()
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

    /** Clears training history only (presets, bookmarks and matches are kept). */
    suspend fun clearHistory() {
        withContext(Dispatchers.Default) {
            queries.deleteAllDrills()
        }
    }

    /**
     * Erases everything stored in the database (training and match history, presets, bookmarks,
     * tutorial cache); used by "Reset all app data".
     */
    suspend fun deleteAllData() {
        withContext(Dispatchers.Default) {
            database.transaction {
                queries.deleteAllDrills()
                queries.deleteAllDrillPresets()
                queries.deleteAllTrainingSections()
                queries.deleteAllTutorialCache()
                database.matchHistoryQueries.deleteAllMatches()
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
        removeLegacyAccountRecord()
        if (repository == null) {
            repository = DrillHistoryRepository(driverFactory)
        }
    }
}
