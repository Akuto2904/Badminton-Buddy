package com.example.badmintonbuddy

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.health.connect.client.records.metadata.Device
import androidx.health.connect.client.records.metadata.Metadata
import java.time.Instant
import java.time.ZoneOffset
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.launch

/** The only Health Connect permission the app asks for. It never reads anything. */
internal val HEALTH_PERMISSIONS: Set<String> = setOf("android.permission.health.WRITE_EXERCISE")

enum class HealthConnectStatus { AVAILABLE, NEEDS_INSTALL_OR_UPDATE, UNAVAILABLE }

/**
 * The connect-client library needs Android 8 (API 26) and Health Connect itself Android 9, while the app
 * supports Android 7. So nothing here touches the library below API 26 (see tools:overrideLibrary in the
 * androidApp manifest).
 */
object HealthConnect {
    private const val PROVIDER_PACKAGE = "com.google.android.apps.healthdata"
    private const val PREFS = "health_connect"
    private const val KEY_STATE = "state"
    /** Lets a match save and its play time arrive together, and groups quick changes. */
    private val SETTLE = 2.seconds
    private val RETRIES = listOf(10.seconds, 1.minutes, 5.minutes)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var started = false

    fun status(context: Context): HealthConnectStatus {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return HealthConnectStatus.UNAVAILABLE
        return when (HealthConnectClient.getSdkStatus(context)) {
            HealthConnectClient.SDK_AVAILABLE -> HealthConnectStatus.AVAILABLE
            HealthConnectClient.SDK_UNAVAILABLE_PROVIDER_UPDATE_REQUIRED -> HealthConnectStatus.NEEDS_INSTALL_OR_UPDATE
            else -> HealthConnectStatus.UNAVAILABLE
        }
    }

    /** Opens Health Connect's Play Store page (Android 13 and lower). False if there is no Play Store. */
    fun openInstallPage(context: Context): Boolean {
        val intent = Intent(Intent.ACTION_VIEW)
            .setPackage("com.android.vending")
            .setData(Uri.parse("market://details?id=$PROVIDER_PACKAGE&url=healthconnect%3A%2F%2Fonboarding"))
            .putExtra("overlay", true)
            .putExtra("callerId", context.packageName)
        return open(context, intent)
    }

    /** Opens Health Connect, where a permission refused twice can still be allowed. */
    @RequiresApi(Build.VERSION_CODES.O)
    fun openSettings(context: Context): Boolean = open(context, HealthConnectClient.getHealthConnectManageDataIntent(context))

    private fun open(context: Context, intent: Intent): Boolean = try {
        context.startActivity(intent)
        true
    } catch (_: ActivityNotFoundException) {
        false
    }

    /** Call from MainActivity.onCreate once the database is initialised. Runs once per process. */
    fun start(context: Context) {
        if (started || Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        started = true
        val app = context.applicationContext
        val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val sync = HealthSync(
            storage = object : HealthStateStorage {
                override fun read(): String? = prefs.getString(KEY_STATE, null)
                override fun write(value: String) = prefs.edit().putString(KEY_STATE, value).apply()
            },
            gateway = HealthConnectGateway(app),
            load = {
                DatabaseProvider.repository?.let { repository ->
                    val planRun = TrainingPlanSession.runner.run
                    HealthSource.of(
                        drills = repository.observeAllDrills().first().map(TrainingSessionDetail::from),
                        matches = repository.matches.observeAll().first(),
                        sessions = repository.plans.observePlayed().first(),
                        playingSince = planRun?.startedAtMillis?.takeIf { planRun.stage == PlanStage.DRILLS }
                    )
                }
            }
        )
        HealthExport.sync = sync
        scope.launch { recordDrillTimes(sync) }
        scope.launch {
            val changes = DatabaseProvider.repository?.observeBackedUpChanges() ?: return@launch
            merge(changes, sync.state.map { it.enabled }.distinctUntilChanged().map { })
                .onStart { emit(Unit) }
                .collectLatest {
                    delay(SETTLE)
                    syncWithRetries(sync)
                }
        }
    }

    /** Gives up after the last retry; the next change or app start tries again. */
    private suspend fun syncWithRetries(sync: HealthSync) {
        var result = sync.sync()
        for (wait in RETRIES) {
            if (result !is HealthSyncResult.Failed) return
            delay(wait)
            result = sync.sync()
        }
        (result as? HealthSyncResult.Failed)?.let { logWarning("HealthConnect", "Sync failed: ${it.reason}") }
    }

    /** Watches the drill engine from outside: a drill's saved row has its end but not its start. */
    private suspend fun recordDrillTimes(sync: HealthSync) {
        var startedAt: Long? = null
        DrillSession.controller.state
            .map { it.session.isDrillActive to it.session.finished }
            .distinctUntilChanged()
            .collect { (active, finished) ->
                // A training plan stays active between its drills, with the result of the last one.
                if (active && finished == null) {
                    startedAt = startedAt ?: currentTimeMillis()
                } else {
                    val start = startedAt
                    if (start != null && finished != null) sync.recordDrill(PlaySpan(start, finished.finishedAtMillis))
                    startedAt = null
                }
            }
    }
}

/** Writes and deletes [ExerciseSessionRecord]s. */
@RequiresApi(Build.VERSION_CODES.O)
private class HealthConnectGateway(private val context: Context) : HealthGateway {
    private val client by lazy { HealthConnectClient.getOrCreate(context) }

    override suspend fun canWrite(): Boolean =
        HealthConnect.status(context) == HealthConnectStatus.AVAILABLE &&
            client.permissionController.getGrantedPermissions().containsAll(HEALTH_PERMISSIONS)

    override suspend fun upsert(workouts: List<HealthWorkout>) {
        client.insertRecords(workouts.map { it.toExerciseSession() })
    }

    override suspend fun delete(clientRecordId: String) {
        client.deleteRecords(ExerciseSessionRecord::class, emptyList(), listOf(clientRecordId))
    }
}

@RequiresApi(Build.VERSION_CODES.O)
internal fun HealthWorkout.toExerciseSession(): ExerciseSessionRecord {
    val phone = Device(type = Device.TYPE_PHONE)
    return ExerciseSessionRecord(
        startTime = Instant.ofEpochMilli(startMillis),
        startZoneOffset = ZoneOffset.ofTotalSeconds(startOffsetSeconds),
        endTime = Instant.ofEpochMilli(endMillis),
        endZoneOffset = ZoneOffset.ofTotalSeconds(endOffsetSeconds),
        metadata = if (timesEstimated) {
            Metadata.unknownRecordingMethod(clientRecordId, clientRecordVersion, phone)
        } else {
            Metadata.activelyRecorded(phone, clientRecordId, clientRecordVersion)
        },
        exerciseType = ExerciseSessionRecord.EXERCISE_TYPE_BADMINTON,
        title = title,
        notes = if (timesEstimated) "Start time estimated" else null
    )
}
