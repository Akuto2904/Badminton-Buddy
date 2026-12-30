package com.example.badmintonbuddy

import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * The files in `filesDir/auto_backup/` (plain java.io, so host tests can use a temp folder).
 * Each file is written atomically: temp file in `staging/` (excluded from backup), fsync, rename.
 * A crash before the rename leaves the previous file untouched.
 */
class AutoBackupStore(val dir: File) {
    private val staging get() = File(dir, AutoBackupFormat.STAGING_DIR)
    private val unrestored get() = File(dir, AutoBackupFormat.UNRESTORED_DIR)
    val snapshotFile get() = File(dir, AutoBackupFormat.SNAPSHOT)
    val settingsFile get() = File(dir, AutoBackupFormat.SETTINGS)

    fun readSnapshot(): String? = readOrNull(snapshotFile)
    fun readSettings(): String? = readOrNull(settingsFile)

    /** Settings first: a crash between the two leaves an older snapshot with newer settings, never the reverse. */
    fun write(snapshotJson: String, settingsJson: String, beforeRename: (File) -> Unit = {}) {
        writeAtomically(settingsFile, settingsJson.encodeToByteArray(), beforeRename)
        writeAtomically(snapshotFile, snapshotJson.encodeToByteArray(), beforeRename)
    }

    /** Total size of what gets backed up (the two files plus any kept, unrestored copy). */
    fun backedUpBytes(): Long =
        listOf(snapshotFile, settingsFile).sumOf { it.length() } +
            (unrestored.listFiles()?.sumOf { it.length() } ?: 0L)

    /**
     * Copies the current files to `unrestored/` so a snapshot that couldn't be imported (newer format,
     * failed import…) survives the next refresh and can be imported by a later app version.
     */
    fun keepUnrestoredCopy() {
        unrestored.mkdirs()
        snapshotFile.takeIf { it.exists() }?.let { writeAtomically(File(unrestored, it.name), it.readBytes()) }
        settingsFile.takeIf { it.exists() }?.let { writeAtomically(File(unrestored, it.name), it.readBytes()) }
    }

    fun readUnrestored(): Pair<String?, String?> =
        readOrNull(File(unrestored, AutoBackupFormat.SNAPSHOT)) to readOrNull(File(unrestored, AutoBackupFormat.SETTINGS))

    fun deleteUnrestored() {
        unrestored.deleteRecursively()
    }

    internal fun writeAtomically(target: File, bytes: ByteArray, beforeRename: (File) -> Unit = {}) {
        staging.mkdirs()
        target.parentFile?.mkdirs()
        val tmp = File(staging, target.name + ".tmp")
        FileOutputStream(tmp).use { out ->
            out.write(bytes)
            out.flush()
            out.fd.sync()
        }
        beforeRename(tmp)
        // rename(2) replaces atomically on Android. Windows (host tests) won't rename over a file.
        if (!tmp.renameTo(target)) {
            try {
                java.nio.file.Files.move(
                    tmp.toPath(), target.toPath(),
                    java.nio.file.StandardCopyOption.ATOMIC_MOVE, java.nio.file.StandardCopyOption.REPLACE_EXISTING
                )
            } catch (e: Throwable) {
                tmp.delete()
                throw IOException("Couldn't move ${tmp.name} into place", e)
            }
        }
    }

    private fun readOrNull(file: File): String? =
        if (file.isFile) runCatching { file.readText() }.getOrNull() else null
}

/**
 * Writes snapshots and performs the startup restore. Kept free of Android framework calls so it
 * runs in host tests; [AutoBackup] wires it to the app.
 */
class AutoBackupEngine(
    private val repository: DrillHistoryRepository,
    private val settings: SettingsStore,
    private val store: AutoBackupStore,
    private val schemaVersion: Long,
    private val appVersion: String = "",
    private val now: () -> Long = { System.currentTimeMillis() },
    /** Where settings are applied (Main on Android, because reminders may ask for a permission). */
    private val settingsContext: CoroutineContext = EmptyCoroutineContext,
    private val log: (String) -> Unit = {},
    /** Test hook: called after each imported row (throw to simulate a failure mid-import). */
    private val afterImportedRow: (Int) -> Unit = {}
) {
    private val writeLock = Mutex()

    /** Reads every row in one transaction and replaces the snapshot. Returns the bytes backed up. */
    suspend fun writeSnapshot(): Long = writeLock.withLock {
        val data = repository.backupSnapshot()
        val prefs = withContext(settingsContext) { settings.backupSettings() to settings.onboardingComplete.value }
        val snapshot = AutoBackupSnapshot(
            formatVersion = AutoBackupFormat.FORMAT_VERSION,
            schemaVersion = schemaVersion,
            createdAtMillis = now(),
            appVersion = appVersion,
            onboarded = prefs.second,
            counts = data.counts(videos = 0),
            data = data
        )
        withContext(Dispatchers.IO) {
            store.write(AutoBackupFormat.encode(snapshot), AutoBackupFormat.encode(prefs.first))
            val bytes = store.backedUpBytes()
            if (bytes > AutoBackupFormat.LIMIT_BYTES) {
                log("Auto Backup snapshot is $bytes bytes, over the 25 MB limit; Google won't back it up")
            } else if (bytes > AutoBackupFormat.WARN_BYTES) {
                log("Auto Backup snapshot is $bytes bytes (warning threshold 10 MB)")
            }
            bytes
        }
    }

    /**
     * Imports the snapshot if — and only if — the database has no user data and the snapshot is
     * valid. All rows go in one transaction; settings (and onboarding) are applied only after it
     * commits. Any failure rolls back, keeps the snapshot, and returns [AutoRestoreResult.Skipped].
     *
     * Only on the [firstLaunch] of an install can the snapshot have come from a backup. After that it
     * is this app's own, so it is left alone: importing it would "restore" a new user's profile, and
     * say so, at every launch until they save something.
     */
    suspend fun restoreIfNeeded(firstLaunch: Boolean = true): AutoRestoreResult {
        return try {
            if (repository.hasUserData()) return AutoRestoreResult.LiveDataKept
            var result: AutoRestoreResult = AutoRestoreResult.NothingToRestore
            val unrestored = withContext(Dispatchers.IO) { store.readUnrestored() }
            if (firstLaunch) {
                val (snapshot, savedSettings) = withContext(Dispatchers.IO) { store.readSnapshot() to store.readSettings() }
                result = restoreFrom(snapshot, savedSettings, keepOnFailure = true)
            }
            // A backup an older app version couldn't import (e.g. a newer format) may be importable now.
            if (result == AutoRestoreResult.NothingToRestore || result is AutoRestoreResult.Skipped) {
                val (oldSnapshot, oldSettings) = unrestored
                if (oldSnapshot != null) {
                    val retry = restoreFrom(oldSnapshot, oldSettings, keepOnFailure = false)
                    if (retry is AutoRestoreResult.Restored) result = retry
                }
            }
            if (result is AutoRestoreResult.Restored) withContext(Dispatchers.IO) { store.deleteUnrestored() }
            result
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            log("Automatic restore failed: $e")
            AutoRestoreResult.Skipped("error: ${e.message}")
        }
    }

    private suspend fun restoreFrom(snapshotJson: String?, settingsJson: String?, keepOnFailure: Boolean): AutoRestoreResult {
        val check = AutoBackupFormat.check(snapshotJson, settingsJson, schemaVersion)
        val skip = { reason: String ->
            log("Automatic restore skipped: $reason")
            if (keepOnFailure) runCatching { store.keepUnrestoredCopy() }
            AutoRestoreResult.Skipped(reason)
        }
        return when (check) {
            SnapshotCheck.Missing -> AutoRestoreResult.NothingToRestore
            is SnapshotCheck.Corrupt -> skip(check.reason)
            is SnapshotCheck.Newer -> skip("snapshot is newer than this app (${check.reason})")
            is SnapshotCheck.Valid -> {
                val snapshot = check.snapshot
                if (snapshot.isEmpty) return AutoRestoreResult.NothingToRestore
                val contents = BackupContents(
                    manifest = BackupManifest(
                        formatVersion = BackupFormat.FORMAT_VERSION,
                        schemaVersion = snapshot.schemaVersion,
                        createdAtMillis = snapshot.createdAtMillis,
                        counts = snapshot.counts
                    ),
                    settings = check.settings,
                    data = snapshot.data,
                    clips = emptyList()
                )
                val plan = BackupMerge.plan(BackupData(), emptySet(), contents, RestoreMode.MERGE, restoreSettings = true)
                try {
                    repository.applyRestore(plan, afterRow = afterImportedRow, requireEmpty = true)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    return skip("import failed and was rolled back: $e")
                }
                withContext(settingsContext) {
                    settings.restoreBackupSettings(check.settings)
                    settings.setOnboardingComplete(true)
                }
                AutoRestoreResult.Restored(snapshot.counts)
            }
        }
    }
}
