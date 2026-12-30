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
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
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

    /** The player's own footwork patterns. */
    val patterns = DrillPatternRepository(database)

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
            val reactions = extras.reactions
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
                reactionMedianMs = reactions?.medianMs?.toLong(),
                reactionBestMs = reactions?.bestMs?.toLong(),
                reactionValid = reactions?.valid?.toLong(),
                reactionAnticipated = reactions?.anticipated?.toLong(),
                reactionMissed = reactions?.missed?.toLong(),
                directionReactions = reactions?.let { ReactionStats.encode(it.perCorner, it.missedPerCorner) },
                fakesShown = reactions?.fakesShown?.toLong(),
                fakesFooled = reactions?.fakesFooled?.toLong()
            )
        }
    }

    /** What Smart mode learns from: the latest [sessions] drills with reactions, newest first; see [ReactionStats.withMisses]. */
    suspend fun recentCornerReactions(sessions: Int): List<List<CornerReaction>> = withContext(Dispatchers.Default) {
        queries.selectRecentReactionDrills(sessions.toLong()).executeAsList().map {
            ReactionStats.withMisses(ReactionStats.decode(it.directionReactions), ReactionStats.decodeMissed(it.directionReactions))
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

    /**
     * Everything the Progress screen needs from [fromMillis] on (0 = all time), plus every drill and
     * match time for streaks. Re-emits whenever a drill or match is saved, so the screen refreshes
     * after the player returns from one. Rows are read and mapped off the main thread.
     */
    fun observeProgressData(fromMillis: Long): Flow<ProgressData> {
        val matchQueries = database.matchHistoryQueries
        return combine(
            queries.selectDrillsSince(fromMillis).asFlow().mapToList(Dispatchers.Default),
            matchQueries.selectMatchesUpdatedSince(fromMillis).asFlow().mapToList(Dispatchers.Default),
            queries.selectDrillTimes().asFlow().mapToList(Dispatchers.Default),
            matchQueries.selectMatchTimes().asFlow().mapToList(Dispatchers.Default),
            queries.selectLatestPace().asFlow().mapToOneOrNull(Dispatchers.Default)
        ) { drills, matches, drillTimes, matchTimes, latestPace ->
            ProgressData(
                sessions = drills.map(TrainingSessionDetail::from),
                matches = matches.map(SavedMatch::from),
                activityMillis = drillTimes + matchTimes.flatMap { listOf(it.createdAtMillis, it.updatedAtMillis) },
                latestPaceSeconds = latestPace?.toFloat()
            )
        }.flowOn(Dispatchers.Default)
    }

    /** When every drill and match was played, for streaks. */
    fun observeActivityTimes(): Flow<List<Long>> = combine(
        queries.selectDrillTimes().asFlow().mapToList(Dispatchers.Default),
        database.matchHistoryQueries.selectMatchTimes().asFlow().mapToList(Dispatchers.Default)
    ) { drills, matches -> drills + matches.flatMap { listOf(it.createdAtMillis, it.updatedAtMillis) } }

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

    /** Saves an imported preset under a name no other preset has, and returns that name. */
    suspend fun importDrillPreset(name: String, config: DrillConfig): String {
        val taken = withContext(Dispatchers.Default) { queries.selectAllDrillPresets().executeAsList().map { it.name } }
        return PatternRules.uniqueName(name, taken).also { saveDrillPreset(it, config) }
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

    suspend fun deleteDrill(id: Long) {
        withContext(Dispatchers.Default) { queries.deleteDrillById(id) }
    }

    /** Clears training history only (presets, bookmarks and matches are kept). */
    suspend fun clearHistory() {
        withContext(Dispatchers.Default) {
            queries.deleteAllDrills()
        }
    }

    /** True when there is any history, match, preset, pattern or bookmark (the tutorial cache doesn't count). */
    suspend fun hasUserData(): Boolean = withContext(Dispatchers.Default) {
        queries.countBackedUpRows().executeAsOne() > 0L
    }

    /**
     * Emits after every change to a backed-up table (drills, matches, presets, patterns, bookmarks), but not
     * for the current state on collection. Nothing is queried; only table change notifications.
     */
    fun observeBackedUpChanges(): Flow<Unit> = merge(
        queries.selectAllDrills().asFlow().drop(1),
        queries.selectAllDrillPresets().asFlow().drop(1),
        queries.selectAllTrainingSections().asFlow().drop(1),
        database.matchHistoryQueries.selectAllMatches().asFlow().drop(1),
        database.drillPatternsQueries.selectAllPatterns().asFlow().drop(1)
    ).map { }

    /** Every row that goes into a backup (not the tutorial cache), read in one consistent transaction. */
    suspend fun backupSnapshot(): BackupData = withContext(Dispatchers.Default) {
        database.transactionWithResult {
            BackupData(
                drills = queries.selectAllDrills().executeAsList().map { d ->
                    BackupDrill(
                        completedAtMillis = d.completedAtMillis,
                        goalMode = d.goalMode,
                        totalSets = d.totalSets,
                        totalReps = d.totalReps,
                        paceSeconds = d.paceSeconds,
                        zonesCount = d.zonesCount,
                        detailVersion = d.detailVersion,
                        activeSeconds = d.activeSeconds,
                        targetReps = d.targetReps,
                        targetDurationSeconds = d.targetDurationSeconds,
                        directionsCsv = d.directionsCsv,
                        fakeCuesEnabled = d.fakeCuesEnabled != 0L,
                        sensorActive = d.sensorActive != 0L,
                        movementPulses = d.movementPulses,
                        measuredMoves = d.measuredMoves,
                        averageSpeedMs = d.averageSpeedMs,
                        topSpeedMs = d.topSpeedMs,
                        directionSpeeds = d.directionSpeeds,
                        reactionMedianMs = d.reactionMedianMs,
                        reactionBestMs = d.reactionBestMs,
                        reactionValid = d.reactionValid,
                        reactionAnticipated = d.reactionAnticipated,
                        reactionMissed = d.reactionMissed,
                        directionReactions = d.directionReactions,
                        fakesShown = d.fakesShown,
                        fakesFooled = d.fakesFooled
                    )
                },
                matches = database.matchHistoryQueries.selectAllMatches().executeAsList().map { m ->
                    BackupMatch(
                        createdAtMillis = m.createdAtMillis,
                        updatedAtMillis = m.updatedAtMillis,
                        matchType = m.matchType,
                        nameA1 = m.nameA1, nameA2 = m.nameA2, nameB1 = m.nameB1, nameB2 = m.nameB2,
                        targetPoints = m.targetPoints,
                        bestOf = m.bestOf,
                        winByTwo = m.winByTwo != 0L,
                        setsA = m.setsA,
                        setsB = m.setsB,
                        setScores = m.setScores,
                        status = m.status,
                        editedAtMillis = m.editedAtMillis
                    )
                },
                presets = queries.selectAllDrillPresets().executeAsList().map { p ->
                    BackupPreset(
                        name = p.name,
                        goalMode = p.goalMode,
                        targetReps = p.targetReps,
                        targetDurationSeconds = p.targetDurationSeconds,
                        totalSets = p.totalSets,
                        intervalSeconds = p.intervalSeconds,
                        directionsCsv = p.directionsCsv,
                        fakeCuesEnabled = p.fakeCuesEnabled != 0L,
                        fakeDurationMs = p.fakeDurationMs,
                        fakeVarianceEnabled = p.fakeVarianceEnabled != 0L,
                        fakeVarianceMs = p.fakeVarianceMs,
                        movementVarianceEnabled = p.movementVarianceEnabled != 0L,
                        movementVarianceSeconds = p.movementVarianceSeconds
                    )
                },
                bookmarks = queries.selectAllTrainingSections().executeAsList().map { b ->
                    BackupBookmark(b.sectionId, b.category, b.title, b.subtitle)
                },
                patterns = database.drillPatternsQueries.selectAllPatterns().executeAsList().map { p ->
                    BackupPattern(p.id, p.name, p.description, p.steps, p.version, p.createdAtMillis)
                }
            )
        }
    }

    /**
     * Writes [plan] in ONE transaction: with [RestorePlan.wipeFirst] the current history, matches,
     * presets, patterns and bookmarks are deleted first. [beforeCommit] runs last inside the transaction (the
     * clip store moves staged videos into place there); if it or any row fails, every change rolls
     * back and the exception is rethrown. [afterRow] is a test hook called after each inserted row.
     * With [requireEmpty] the transaction first checks that there is no user data and throws
     * [IllegalStateException] (changing nothing) if there is, so an automatic restore never lands on
     * top of data written in the meantime.
     */
    suspend fun applyRestore(
        plan: RestorePlan,
        afterRow: (Int) -> Unit = {},
        requireEmpty: Boolean = false,
        beforeCommit: () -> Unit = {}
    ) = withContext(Dispatchers.Default) {
        database.transaction {
            check(!requireEmpty || queries.countBackedUpRows().executeAsOne() == 0L) { "The database already has data" }
            if (plan.wipeFirst) {
                queries.deleteAllDrills()
                queries.deleteAllDrillPresets()
                queries.deleteAllTrainingSections()
                database.matchHistoryQueries.deleteAllMatches()
                database.drillPatternsQueries.deleteAllPatterns()
            }
            var rows = 0
            // Oldest first, so autoincrement ids follow the original order.
            plan.drills.sortedBy { it.completedAtMillis }.forEach { d ->
                queries.insertDrillWithDetails(
                    completedAtMillis = d.completedAtMillis,
                    goalMode = d.goalMode,
                    totalSets = d.totalSets,
                    totalReps = d.totalReps,
                    paceSeconds = d.paceSeconds,
                    zonesCount = d.zonesCount,
                    detailVersion = d.detailVersion,
                    activeSeconds = d.activeSeconds,
                    targetReps = d.targetReps,
                    targetDurationSeconds = d.targetDurationSeconds,
                    directionsCsv = d.directionsCsv,
                    fakeCuesEnabled = if (d.fakeCuesEnabled) 1L else 0L,
                    sensorActive = if (d.sensorActive) 1L else 0L,
                    movementPulses = d.movementPulses,
                    measuredMoves = d.measuredMoves,
                    averageSpeedMs = d.averageSpeedMs,
                    topSpeedMs = d.topSpeedMs,
                    directionSpeeds = d.directionSpeeds,
                    reactionMedianMs = d.reactionMedianMs,
                    reactionBestMs = d.reactionBestMs,
                    reactionValid = d.reactionValid,
                    reactionAnticipated = d.reactionAnticipated,
                    reactionMissed = d.reactionMissed,
                    directionReactions = d.directionReactions,
                    fakesShown = d.fakesShown,
                    fakesFooled = d.fakesFooled
                )
                afterRow(++rows)
            }
            plan.matches.sortedBy { it.createdAtMillis }.forEach { m ->
                database.matchHistoryQueries.insertMatch(
                    createdAtMillis = m.createdAtMillis,
                    updatedAtMillis = m.updatedAtMillis,
                    matchType = m.matchType,
                    nameA1 = m.nameA1, nameA2 = m.nameA2, nameB1 = m.nameB1, nameB2 = m.nameB2,
                    targetPoints = m.targetPoints,
                    bestOf = m.bestOf,
                    winByTwo = if (m.winByTwo) 1L else 0L,
                    setsA = m.setsA,
                    setsB = m.setsB,
                    setScores = m.setScores,
                    status = m.status,
                    editedAtMillis = m.editedAtMillis
                )
                afterRow(++rows)
            }
            // Presets list newest first (ORDER BY id DESC), so insert in reverse to keep their order.
            plan.presets.asReversed().forEach { p ->
                queries.insertDrillPreset(
                    name = p.name,
                    goalMode = p.goalMode,
                    targetReps = p.targetReps,
                    targetDurationSeconds = p.targetDurationSeconds,
                    totalSets = p.totalSets,
                    intervalSeconds = p.intervalSeconds,
                    directionsCsv = p.directionsCsv,
                    fakeCuesEnabled = if (p.fakeCuesEnabled) 1L else 0L,
                    fakeDurationMs = p.fakeDurationMs,
                    fakeVarianceEnabled = if (p.fakeVarianceEnabled) 1L else 0L,
                    fakeVarianceMs = p.fakeVarianceMs,
                    movementVarianceEnabled = if (p.movementVarianceEnabled) 1L else 0L,
                    movementVarianceSeconds = p.movementVarianceSeconds
                )
                afterRow(++rows)
            }
            plan.bookmarks.asReversed().forEach { b ->
                queries.insertTrainingSection(b.sectionId, b.category, b.title, b.subtitle)
                afterRow(++rows)
            }
            plan.patterns.asReversed().forEach { p ->
                database.drillPatternsQueries.insertPattern(p.id, p.name, p.description, p.steps, p.version, p.createdAtMillis)
                afterRow(++rows)
            }
            beforeCommit()
        }
    }

    /**
     * Erases everything stored in the database (training and match history, presets, patterns, bookmarks,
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
                database.drillPatternsQueries.deleteAllPatterns()
            }
        }
    }
}

data class ProgressData(
    val sessions: List<TrainingSessionDetail>,
    val matches: List<SavedMatch>,
    /** Every drill and match time (all history), for streaks. */
    val activityMillis: List<Long>,
    /** Pace of the most recent drill; null with no history. */
    val latestPaceSeconds: Float?
)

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
