package com.example.badmintonbuddy

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import com.example.badmintonbuddy.db.BadmintonDatabase
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.Calendar
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.job
import kotlinx.coroutines.withContext
import kotlin.coroutines.coroutineContext

/** A decrypted, fully validated backup waiting for the user to choose Merge or Replace. */
class PreparedRestore internal constructor(
    val contents: BackupContents,
    val fileBytes: Long,
    internal val staging: File
)

data class BackupEstimate(val dataBytes: Long, val videoBytes: Long, val videoCount: Int)

/**
 * Android backup, restore and CSV export, all through the Storage Access Framework (the user picks
 * the file; no storage permission). Everything runs on the IO dispatcher and streams.
 */
internal object AndroidBackup {
    private fun context(): Context =
        AndroidAppContext.applicationContext ?: throw BackupException("App storage is not ready yet. Try again in a moment.")

    private fun repository(): DrillHistoryRepository =
        DatabaseProvider.repository ?: throw BackupException("App storage is not ready yet. Try again in a moment.")

    /** ISO local date-time, e.g. "2026-11-30T18:05:00". */
    fun localIsoDateTime(millis: Long): String {
        val c = Calendar.getInstance().apply { timeInMillis = millis }
        return HistoryCsv.isoDateTime(
            c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH),
            c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE), c.get(Calendar.SECOND)
        )
    }

    fun today(): String = localIsoDateTime(System.currentTimeMillis()).take(10)

    suspend fun estimate(): BackupEstimate = withContext(Dispatchers.IO) {
        val data = repository().backupSnapshot()
        val json = BackupFormat.json.encodeToString(BackupData.serializer(), data).length.toLong()
        val clips = PracticeClipStore.list()
        val videoBytes = clips.sumOf { runCatching { PracticeClipStore.plainSize(it.id) }.getOrDefault(it.sizeBytes) }
        BackupEstimate(dataBytes = json + 4096, videoBytes = videoBytes, videoCount = clips.size)
    }

    /**
     * Writes an encrypted backup to [uri]. Cancelling (the coroutine) or any failure deletes the
     * partial file. On success the backup time is recorded in settings.
     */
    suspend fun export(uri: Uri, password: String, includeVideos: Boolean, onProgress: (BackupProgress) -> Unit) =
        withContext(Dispatchers.IO) {
            val resolver = context().contentResolver
            val job = coroutineContext.job
            try {
                onProgress(BackupProgress("Encrypting with your password"))
                val header = BackupCrypto.newHeader()
                val key = BackupCrypto.deriveKey(password, header)
                coroutineContext.ensureActive()
                onProgress(BackupProgress("Reading your data", 0f))
                val data = repository().backupSnapshot()
                val clips = if (includeVideos) {
                    PracticeClipStore.list().map { BackupClip.from(it).copy(sizeBytes = PracticeClipStore.plainSize(it.id)) }
                } else emptyList()
                val now = System.currentTimeMillis()
                val manifest = BackupManifest(
                    formatVersion = BackupFormat.FORMAT_VERSION,
                    appVersion = appVersion(),
                    schemaVersion = BadmintonDatabase.Schema.version,
                    createdAtMillis = now,
                    counts = data.counts(clips.size),
                    includesVideos = includeVideos
                )
                val total = (clips.sumOf { it.sizeBytes } + 64 * 1024).toFloat()
                val source = object : BackupClipSource {
                    override fun plainSize(id: String) = clips.first { it.id == id }.sizeBytes
                    override fun copyTo(id: String, out: BackupOutput) = PracticeClipStore.copyPlain(id, out)
                }
                val stream = resolver.openOutputStream(uri, "wt") ?: resolver.openOutputStream(uri)
                    ?: throw BackupException("Couldn't open the file to save the backup.")
                var step = "Saving"
                var lastPercent = -1
                stream.buffered(1 shl 16).use { out ->
                    val counting = object : BackupOutput {
                        var written = 0L
                        override fun write(bytes: ByteArray, offset: Int, length: Int) {
                            job.ensureActive()
                            out.write(bytes, offset, length)
                            written += length
                            val fraction = (written / total).coerceAtMost(1f)
                            val percent = (fraction * 100).toInt()
                            if (percent != lastPercent) { lastPercent = percent; onProgress(BackupProgress(step, fraction)) }
                        }
                    }
                    BackupArchive.write(
                        counting, header, key, manifest, SettingsRepository.backupSettings(), data, clips,
                        if (includeVideos) source else null,
                        onStep = { step = it; onProgress(BackupProgress(it, lastPercent.coerceAtLeast(0) / 100f)) }
                    )
                }
                withContext(Dispatchers.Main) { SettingsRepository.setLastBackupMillis(now) }
                manifest
            } catch (e: Throwable) {
                runCatching { DocumentsContract.deleteDocument(resolver, uri) }
                throw e
            }
        }

    /**
     * Decrypts and validates the whole backup at [uri] (every chunk, CRC and JSON entry), staging its
     * videos re-encrypted for this phone. Nothing in the app changes here; [discard] undoes the staging.
     */
    suspend fun prepareRestore(uri: Uri, password: String, onProgress: (BackupProgress) -> Unit): PreparedRestore =
        withContext(Dispatchers.IO) {
            val resolver = context().contentResolver
            val job = coroutineContext.job
            val fileSize = querySize(resolver, uri)
            val staging = PracticeClipStore.newStagingDir()
            try {
                val stream = try {
                    resolver.openInputStream(uri)
                } catch (e: Exception) {
                    throw BackupException("Couldn't open that file.", e)
                } ?: throw BackupException("Couldn't open that file.")
                stream.buffered(1 shl 16).use { input ->
                    var read = 0L
                    var step = "Checking the backup"
                    var lastPercent = -1
                    val raw = object : BackupInput {
                        override fun read(bytes: ByteArray, offset: Int, length: Int): Int {
                            job.ensureActive()
                            val n = try { input.read(bytes, offset, length) } catch (e: IOException) {
                                throw BackupException("Couldn't read that file.", e)
                            }
                            if (n > 0) read += n
                            if (fileSize != null && fileSize > 0) {
                                val percent = (read * 100 / fileSize).toInt()
                                if (percent != lastPercent) { lastPercent = percent; onProgress(BackupProgress(step, percent / 100f)) }
                            }
                            return n
                        }
                    }
                    val header = BackupCrypto.Header.read(raw)
                    onProgress(BackupProgress("Unlocking with your password"))
                    val key = BackupCrypto.deriveKey(password, header)
                    val sink = object : BackupClipSink {
                        override fun store(clip: BackupClip, size: Long, input: BackupInput) =
                            PracticeClipStore.stageClip(staging, clip.id, size, input.asInputStream())
                    }
                    val contents = BackupArchive.read(raw, header, key, sink, onStep = { step = it })
                    PreparedRestore(contents, fileSize ?: read, staging)
                }
            } catch (e: Throwable) {
                staging.deleteRecursively()
                throw e
            }
        }

    /**
     * Applies a prepared restore: all rows in one SQLDelight transaction, with the staged videos moved
     * into place as the transaction's last step. Any failure rolls the database back and puts the old
     * videos back. Settings are applied only after that succeeds.
     */
    suspend fun applyRestore(prepared: PreparedRestore, mode: RestoreMode, restoreSettings: Boolean): RestorePlan {
        val repository = repository()
        val plan = try {
            PracticeClipStore.withRestoreLock { scope ->
                val plan = BackupMerge.plan(repository.backupSnapshot(), scope.currentIds, prepared.contents, mode, restoreSettings)
                // Replace only wipes this phone's videos when the backup brings videos of its own.
                val replaceClips = plan.wipeFirst && prepared.contents.manifest.includesVideos
                val clips = scope.prepare(prepared.staging, plan.clips, replaceClips)
                try {
                    repository.applyRestore(plan, beforeCommit = clips::apply)
                } catch (e: Throwable) {
                    clips.undo()
                    throw e
                }
                clips.finish()
                plan
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: BackupException) {
            throw e
        } catch (e: Exception) {
            throw BackupException("Couldn't restore the backup. Nothing was changed.", e)
        }
        plan.settings?.let { withContext(Dispatchers.Main) { SettingsRepository.restoreBackupSettings(it) } }
        AppDataEvents.notifyRestored()
        return plan
    }

    fun discard(prepared: PreparedRestore) {
        prepared.staging.deleteRecursively()
    }

    /** Saves drills.csv and matches.csv in one ZIP at [uri]; a failure deletes the partial file. */
    suspend fun exportCsv(uri: Uri) = withContext(Dispatchers.IO) {
        val resolver = context().contentResolver
        try {
            val data = repository().backupSnapshot()
            val stream = resolver.openOutputStream(uri, "wt") ?: resolver.openOutputStream(uri)
                ?: throw BackupException("Couldn't open the file to save the export.")
            stream.buffered().use { out -> HistoryCsv.writeZip(out.asBackupOutput(), data, ::localIsoDateTime) }
        } catch (e: Throwable) {
            runCatching { DocumentsContract.deleteDocument(resolver, uri) }
            throw e
        }
    }

    private fun appVersion(): String = runCatching {
        val context = context()
        @Suppress("DEPRECATION")
        context.packageManager.getPackageInfo(context.packageName, 0).versionName
    }.getOrNull().orEmpty()

    private fun querySize(resolver: ContentResolver, uri: Uri): Long? = runCatching {
        resolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { c ->
            if (c.moveToFirst() && !c.isNull(0)) c.getLong(0) else null
        }
    }.getOrNull()

    private fun BackupInput.asInputStream(): InputStream = object : InputStream() {
        override fun read(): Int {
            val one = ByteArray(1)
            return if (this@asInputStream.read(one, 0, 1) <= 0) -1 else one[0].toInt() and 0xFF
        }
        override fun read(b: ByteArray, off: Int, len: Int): Int = if (len == 0) 0 else this@asInputStream.read(b, off, len)
    }

    private fun OutputStream.asBackupOutput(): BackupOutput = object : BackupOutput {
        override fun write(bytes: ByteArray, offset: Int, length: Int) = this@asBackupOutput.write(bytes, offset, length)
    }
}
