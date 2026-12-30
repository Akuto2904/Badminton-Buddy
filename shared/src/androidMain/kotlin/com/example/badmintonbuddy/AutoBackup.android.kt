package com.example.badmintonbuddy

import android.app.backup.BackupManager
import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.badmintonbuddy.db.BadmintonDatabase
import java.io.File
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Automatic backup through Android Auto Backup. Only `filesDir/auto_backup/` is backed up (see
 * res/xml/backup_rules.xml and data_extraction_rules.xml in androidApp); this keeps a consistent
 * snapshot there and restores it on the first launch after a new install or reinstall.
 *
 * Order matters: no snapshot is written until the startup restore check has finished, or an empty
 * new install could overwrite the restored snapshot before it is imported.
 */
object AutoBackup {
    private const val TAG = "AutoBackup"
    /**
     * Device-local state. SharedPreferences are excluded from backup and go when the app is deleted,
     * so only a new install starts unchecked. "Reset all app data" leaves it set.
     */
    private const val PREFS = "auto_backup_state"
    private const val KEY_RESTORE_CHECKED = "restore_checked"
    private const val DAILY_WORK = "auto-backup-daily-snapshot"
    private const val MIN_INTERVAL_MS = 30_000L
    private const val COALESCE_MS = 2_000L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var started = false
    @Volatile private var engine: AutoBackupEngine? = null
    @Volatile private var throttle: SnapshotThrottle? = null

    /** Call from MainActivity.onCreate after the database is initialised. Runs once per process. */
    fun start(context: Context) {
        if (started) return
        started = true
        val app = context.applicationContext
        val engine = engine(app) ?: return
        AutoRestoreStatus.begin()
        scope.launch {
            val result = engine.restoreIfNeeded(firstLaunch = !restoreChecked(app))
            Log.i(TAG, "Startup restore check: $result")
            // Saved before the "Welcome back" message shows, so closing the app can't make it show again.
            app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_RESTORE_CHECKED, true).commit()
            withContext(Dispatchers.Main) {
                AutoRestoreStatus.finish((result as? AutoRestoreResult.Restored)?.let { AutoBackupFormat.welcomeBackMessage(it.counts) })
                if (result is AutoRestoreResult.Restored) AppDataEvents.notifyRestored()
            }

            val throttle = SnapshotThrottle(
                scope = scope,
                minIntervalMs = MIN_INTERVAL_MS,
                coalesceMs = COALESCE_MS,
                now = System::currentTimeMillis,
                write = { write(app, engine) },
                onError = { Log.w(TAG, "Snapshot write failed", it) }
            )
            this@AutoBackup.throttle = throttle
            val repository = DatabaseProvider.repository
            launch {
                merge(
                    repository?.observeBackedUpChanges() ?: kotlinx.coroutines.flow.emptyFlow(),
                    SettingsRepository.backedUpChanges()
                ).collect { throttle.request() }
            }
            // A fresh snapshot each launch also picks up schema changes after an app update.
            throttle.request()
            scheduleDaily(app)
        }
    }

    /** The app went to the background: write any pending change now rather than in up to 30 s. */
    fun onAppBackgrounded() {
        val throttle = throttle ?: return
        scope.launch { throttle.flush() }
    }

    /** Writes immediately (after "Reset all app data"), if the startup check has run. */
    suspend fun refreshNow(context: Context) {
        val app = context.applicationContext
        if (!restoreChecked(app)) return
        val engine = engine(app) ?: return
        runCatching { write(app, engine) }.onFailure { Log.w(TAG, "Snapshot write failed", it) }
    }

    /** Daily safety net, run by [AutoBackupWorker], possibly in a process with no activity. */
    internal suspend fun writeFromWorker(context: Context): Boolean {
        val app = context.applicationContext
        if (!restoreChecked(app)) return true
        if (DatabaseProvider.repository == null) DatabaseProvider.init(createDatabaseDriverFactory(app))
        val engine = engine(app) ?: return false
        return runCatching { write(app, engine) }
            .onFailure { Log.w(TAG, "Daily snapshot failed", it) }
            .isSuccess
    }

    private suspend fun write(app: Context, engine: AutoBackupEngine) {
        val bytes = engine.writeSnapshot()
        Log.d(TAG, "Snapshot written ($bytes bytes)")
        BackupManager(app).dataChanged()
    }

    private fun restoreChecked(app: Context) =
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_RESTORE_CHECKED, false)

    private fun engine(app: Context): AutoBackupEngine? {
        engine?.let { return it }
        val repository = DatabaseProvider.repository ?: return null
        return AutoBackupEngine(
            repository = repository,
            settings = SettingsRepository,
            store = AutoBackupStore(File(app.filesDir, AutoBackupFormat.DIR)),
            schemaVersion = BadmintonDatabase.Schema.version,
            appVersion = appVersion(app),
            settingsContext = Dispatchers.Main,
            log = { Log.w(TAG, it) }
        ).also { engine = it }
    }

    private fun scheduleDaily(app: Context) {
        runCatching {
            WorkManager.getInstance(app).enqueueUniquePeriodicWork(
                DAILY_WORK,
                ExistingPeriodicWorkPolicy.KEEP,
                // The startup refresh has just run, so the first daily run waits a day rather than
                // firing (and writing a duplicate snapshot) as soon as the work is enqueued.
                PeriodicWorkRequestBuilder<AutoBackupWorker>(1, TimeUnit.DAYS)
                    .setInitialDelay(1, TimeUnit.DAYS)
                    .build()
            )
        }.onFailure { Log.w(TAG, "Couldn't schedule the daily snapshot", it) }
    }

    private fun appVersion(app: Context): String = runCatching {
        @Suppress("DEPRECATION")
        app.packageManager.getPackageInfo(app.packageName, 0).versionName
    }.getOrNull().orEmpty()
}

/** Refreshes the automatic-backup snapshot once a day, in case a change was missed. */
class AutoBackupWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result =
        if (AutoBackup.writeFromWorker(applicationContext)) Result.success() else Result.retry()
}

actual suspend fun refreshAutoBackupNow() {
    AndroidAppContext.applicationContext?.let { AutoBackup.refreshNow(it) }
}
