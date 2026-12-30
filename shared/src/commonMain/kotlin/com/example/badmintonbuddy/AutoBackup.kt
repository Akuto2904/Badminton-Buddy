package com.example.badmintonbuddy

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Automatic backup (Android Auto Backup / Google backup). The app keeps a consistent snapshot in
 * `filesDir/auto_backup/`, and only that folder is backed up; the live database never is.
 * - `snapshot.json`  — [AutoBackupSnapshot]: versions, time, counts and all rows ([BackupData]).
 * - `settings.json`  — [BackupSettings], the same settings a `.bbbackup` file carries.
 * Both reuse the manual backup's serialisation ([BackupFormat.json]) so there is one data format.
 */
object AutoBackupFormat {
    /**
     * Version of [AutoBackupSnapshot]. A snapshot with a higher version is never imported; older ones
     * always are (missing fields take their defaults).
     * 1: first version. 2: matches carry `editedAtMillis`. 3: settings carry the drill call settings.
     * 4: drill patterns, and settings carry shot calls, handedness and corner labels.
     * 5: drills carry reaction times. 6: settings carry the theme, marked fakes, the countdown and the weekly goal.
     * 7: training plans the player has started.
     */
    const val FORMAT_VERSION = 7

    const val DIR = "auto_backup"
    const val SNAPSHOT = "snapshot.json"
    const val SETTINGS = "settings.json"
    /** Temp files are written here (excluded from backup) and renamed into [DIR]. */
    const val STAGING_DIR = "staging"
    /** Copies of a snapshot that couldn't be imported, so a later app version can still use it. */
    const val UNRESTORED_DIR = "unrestored"

    /** Auto Backup stops backing up an app whose data passes 25 MB; warn well before that. */
    const val WARN_BYTES = 10L * 1024 * 1024
    const val LIMIT_BYTES = 25L * 1024 * 1024

    fun encode(snapshot: AutoBackupSnapshot): String =
        BackupFormat.json.encodeToString(AutoBackupSnapshot.serializer(), snapshot)

    fun encode(settings: BackupSettings): String =
        BackupFormat.json.encodeToString(BackupSettings.serializer(), settings)

    /**
     * Decides whether a snapshot may be imported by an app whose database is at [currentSchema].
     * Both files must be present and parse; counts must match the rows (a partial file fails);
     * a newer format or schema means this app is older than the data, so it is skipped.
     * An older schema is fine: fields it lacks take their defaults.
     */
    fun check(snapshotJson: String?, settingsJson: String?, currentSchema: Long): SnapshotCheck {
        if (snapshotJson == null && settingsJson == null) return SnapshotCheck.Missing
        if (snapshotJson == null) return SnapshotCheck.Corrupt("snapshot.json is missing")
        if (settingsJson == null) return SnapshotCheck.Corrupt("settings.json is missing")
        val snapshot = try {
            BackupFormat.json.decodeFromString(AutoBackupSnapshot.serializer(), snapshotJson)
        } catch (e: Exception) {
            return SnapshotCheck.Corrupt("snapshot.json doesn't parse: ${e.message?.take(120)}")
        }
        if (snapshot.formatVersion > FORMAT_VERSION) {
            return SnapshotCheck.Newer("format ${snapshot.formatVersion} is newer than $FORMAT_VERSION")
        }
        if (snapshot.formatVersion < 1) return SnapshotCheck.Corrupt("format version ${snapshot.formatVersion}")
        if (snapshot.schemaVersion > currentSchema) {
            return SnapshotCheck.Newer("schema ${snapshot.schemaVersion} is newer than $currentSchema")
        }
        if (snapshot.schemaVersion < 1) return SnapshotCheck.Corrupt("schema version ${snapshot.schemaVersion}")
        if (snapshot.counts != snapshot.data.counts(videos = 0)) {
            return SnapshotCheck.Corrupt("counts ${snapshot.counts} don't match the rows")
        }
        val settings = try {
            BackupFormat.json.decodeFromString(BackupSettings.serializer(), settingsJson)
        } catch (e: Exception) {
            return SnapshotCheck.Corrupt("settings.json doesn't parse: ${e.message?.take(120)}")
        }
        return SnapshotCheck.Valid(snapshot, settings)
    }

    /**
     * "Welcome back: restored 42 drills and 7 matches from your Google backup. …". Zero counts are
     * left out; with no drills or matches it names presets/patterns/plans/bookmarks, and with nothing at all
     * (only the profile came back) it says "your profile and settings".
     */
    fun welcomeBackMessage(counts: BackupCounts): String {
        fun count(n: Int, one: String, many: String) = if (n == 1) "1 $one" else "$n $many"
        val history = listOfNotNull(
            counts.drills.takeIf { it > 0 }?.let { count(it, "drill", "drills") },
            counts.matches.takeIf { it > 0 }?.let { count(it, "match", "matches") }
        )
        val saved = listOfNotNull(
            counts.presets.takeIf { it > 0 }?.let { count(it, "preset", "presets") },
            counts.patterns.takeIf { it > 0 }?.let { count(it, "pattern", "patterns") },
            counts.plans.takeIf { it > 0 }?.let { count(it, "training plan", "training plans") },
            counts.bookmarks.takeIf { it > 0 }?.let { count(it, "bookmark", "bookmarks") }
        )
        val parts = history.ifEmpty { saved }.ifEmpty { listOf("your profile and settings") }
        val what = if (parts.size > 2) parts.dropLast(1).joinToString(", ") + " and " + parts.last() else parts.joinToString(" and ")
        return "Welcome back: restored $what from your Google backup. " +
            "Form videos aren't included in automatic backups."
    }
}

/** `snapshot.json`. Counts are checked against the lists before importing. */
@Serializable
data class AutoBackupSnapshot(
    @SerialName("formatVersion") val formatVersion: Int = 0,
    @SerialName("schemaVersion") val schemaVersion: Long = 0,
    @SerialName("createdAtMillis") val createdAtMillis: Long = 0,
    @SerialName("appVersion") val appVersion: String = "",
    /** Whether onboarding was finished; a restore with no rows still skips onboarding when true. */
    @SerialName("onboarded") val onboarded: Boolean = false,
    @SerialName("counts") val counts: BackupCounts = BackupCounts(),
    @SerialName("data") val data: BackupData = BackupData()
) {
    /** Nothing worth restoring: no rows and onboarding never finished (e.g. right after a reset). */
    val isEmpty: Boolean
        get() = !onboarded && data.drills.isEmpty() && data.matches.isEmpty() &&
            data.presets.isEmpty() && data.bookmarks.isEmpty() && data.patterns.isEmpty() && data.plans.isEmpty()
}

sealed interface SnapshotCheck {
    data object Missing : SnapshotCheck
    data class Corrupt(val reason: String) : SnapshotCheck
    data class Newer(val reason: String) : SnapshotCheck
    data class Valid(val snapshot: AutoBackupSnapshot, val settings: BackupSettings) : SnapshotCheck
}

/** What the startup restore check did. */
sealed interface AutoRestoreResult {
    /** The database already had data, so the live data wins. */
    data object LiveDataKept : AutoRestoreResult
    /** No snapshot from a backup, or an empty one. */
    data object NothingToRestore : AutoRestoreResult
    /** Skipped (corrupt, partial, newer, or the import failed and was rolled back). The file is kept. */
    data class Skipped(val reason: String) : AutoRestoreResult
    data class Restored(val counts: BackupCounts) : AutoRestoreResult
}

/**
 * Startup restore state for the UI: while [checking], the app shows a brief loading screen instead
 * of onboarding; [message] is the "Welcome back" note, set only when a backup was really restored,
 * which can happen once per install.
 */
object AutoRestoreStatus {
    private val _checking = MutableStateFlow(false)
    val checking: StateFlow<Boolean> = _checking.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    fun begin() { _checking.value = true }

    fun finish(message: String?) {
        _message.value = message
        _checking.value = false
    }

    fun dismissMessage() { _message.value = null }
}

/**
 * Coalesces snapshot requests: the first write happens [coalesceMs] after a request (so a burst of
 * changes becomes one write), and writes are at least [minIntervalMs] apart. [flush] writes any
 * pending change now (e.g. when the app goes to the background). Writes never overlap.
 */
class SnapshotThrottle(
    private val scope: CoroutineScope,
    private val minIntervalMs: Long,
    private val coalesceMs: Long,
    private val now: () -> Long,
    private val write: suspend () -> Unit,
    private val onError: (Throwable) -> Unit = {}
) {
    private val lock = Mutex()
    private var dirty = false
    private var scheduled: Job? = null
    private var lastWriteAt: Long? = null

    fun request() {
        scope.launch {
            lock.withLock {
                dirty = true
                if (scheduled?.isActive == true) return@withLock
                val sinceLast = lastWriteAt?.let { now() - it }
                val wait = maxOf(coalesceMs, if (sinceLast == null) 0 else minIntervalMs - sinceLast)
                scheduled = scope.launch {
                    delay(wait)
                    writeIfDirty()
                }
            }
        }
    }

    /** Writes now if anything changed since the last write. */
    suspend fun flush() = writeIfDirty()

    private suspend fun writeIfDirty() = lock.withLock {
        // A request arriving during this write must schedule a new one.
        if (scheduled?.isActive == true && scheduled != currentJob()) scheduled?.cancel()
        scheduled = null
        if (!dirty) return@withLock
        dirty = false
        try {
            write()
        } catch (e: CancellationException) {
            dirty = true
            throw e
        } catch (e: Throwable) {
            dirty = true
            onError(e)
        }
        lastWriteAt = now()
    }

    private suspend fun currentJob(): Job? = kotlin.coroutines.coroutineContext[Job]
}

/** Writes the automatic-backup snapshot right away (after "Reset all app data"). No-op on iOS. */
expect suspend fun refreshAutoBackupNow()
