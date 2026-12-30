package com.example.badmintonbuddy

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

private const val TAG = "DrillService"

/**
 * Pocket mode on Android: [DrillService] keeps the app running (and allowed to play sound) for the whole
 * drill, including pauses, and a partial wake lock keeps the timers firing while it isn't paused.
 * Main thread only.
 */
actual object PlatformDrillBackground : DrillBackground {
    /**
     * Safety timeout. The lock is renewed while cues keep coming, so if the engine ever stalls or the
     * drill is lost, the phone can sleep again within this time.
     */
    private const val LOCK_TIMEOUT_MILLIS = 2 * 60_000L
    private const val LOCK_RENEW_MILLIS = 30_000L

    override val unavailableMessage: String? = null

    /** True from the start of a drill to its end. The service stops itself when this turns false. */
    internal val active = MutableStateFlow(false)

    private var wakeLock: PowerManager.WakeLock? = null
    private var renewedAt = 0L

    override fun running() {
        val context = AndroidAppContext.applicationContext ?: return
        if (!active.value) {
            active.value = true
            try {
                ContextCompat.startForegroundService(context, Intent(context, DrillService::class.java))
            } catch (e: Exception) {
                // The drill still runs; it just isn't protected in the background.
                Log.w(TAG, "Unable to start the drill service", e)
            }
        }
        val now = SystemClock.elapsedRealtime()
        if (wakeLock?.isHeld == true && now - renewedAt < LOCK_RENEW_MILLIS) return
        try {
            val lock = wakeLock ?: (context.getSystemService(Context.POWER_SERVICE) as PowerManager)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "BadmintonBuddy:drill")
                .apply { setReferenceCounted(false) }
                .also { wakeLock = it }
            lock.acquire(LOCK_TIMEOUT_MILLIS)
            renewedAt = now
        } catch (e: Exception) {
            Log.w(TAG, "Unable to hold the wake lock", e)
        }
    }

    override fun paused() = releaseLock()

    override fun ended() {
        releaseLock()
        active.value = false
    }

    private fun releaseLock() {
        runCatching { wakeLock?.takeIf { it.isHeld }?.release() }
    }
}

/**
 * Foreground service shown while a drill is running or paused. It only displays the session and forwards
 * the notification's buttons; the drill itself runs in [DrillSessionController].
 *
 * It must start while the app is on screen: Android 17 silences background audio from a service that was
 * started in the background. That is why it stays up through pauses instead of restarting on resume.
 */
class DrillService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val controller get() = DrillSession.controller
    private var lastStartId = 0

    private val actions = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                ACTION_TOGGLE_PAUSE -> controller.togglePause()
                ACTION_END -> controller.endDrill()
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createChannel()
        ContextCompat.registerReceiver(
            this,
            actions,
            IntentFilter().apply {
                addAction(ACTION_TOGGLE_PAUSE)
                addAction(ACTION_END)
            },
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val firstStart = lastStartId == 0
        lastStartId = startId
        try {
            ServiceCompat.startForeground(
                this,
                NOTIFICATION_ID,
                buildNotification(controller.state.value),
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
                } else {
                    0
                }
            )
        } catch (e: Exception) {
            Log.w(TAG, "Unable to enter the foreground", e)
            stopSelf()
            return START_NOT_STICKY
        }
        // Only after startForeground: a service that stops before it crashes the app.
        if (firstStart) observeDrill() else if (!PlatformDrillBackground.active.value) finish()
        return START_NOT_STICKY
    }

    @SuppressLint("MissingPermission") // Without the permission the update is simply not shown.
    private fun observeDrill() {
        scope.launch {
            PlatformDrillBackground.active.collect { active -> if (!active) finish() }
        }
        scope.launch {
            // Speed readings change the state several times a second; only redraw when the text would change.
            controller.state
                .map { Triple(drillNotificationText(it), it.session.isPaused, it.session.isDrillActive) }
                .distinctUntilChanged()
                .collect { (_, _, drillActive) ->
                    if (drillActive && PlatformDrillBackground.active.value) {
                        notificationManager().notify(NOTIFICATION_ID, buildNotification(controller.state.value))
                    }
                }
        }
    }

    private fun finish() {
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        // With a newer start already on its way, this keeps the service alive for it.
        stopSelf(lastStartId)
    }

    /** Swiping the app away from Recents ends the drill, so it can't run on unseen. */
    override fun onTaskRemoved(rootIntent: Intent?) {
        controller.endDrill()
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        scope.cancel()
        runCatching { unregisterReceiver(actions) }
        super.onDestroy()
    }

    private fun notificationManager() = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    private fun createChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        notificationManager().createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Running drill", NotificationManager.IMPORTANCE_LOW).apply {
                description = "Progress, Pause and End while a footwork drill is running."
                setShowBadge(false)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }
        )
    }

    private fun buildNotification(state: FootworkUiState): Notification {
        val text = drillNotificationText(state)
        val progress = DrillLiveProgress.of(state)
        val paused = state.session.isPaused
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(if (paused) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play)
            .setContentTitle(text.title)
            .setContentText(text.text)
            .setOngoing(true)
            .setSilent(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setCategory(NotificationCompat.CATEGORY_WORKOUT)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .addAction(0, if (paused) "Resume" else "Pause", action(ACTION_TOGGLE_PAUSE, 1))
            .addAction(0, "End", action(ACTION_END, 2))
            .apply {
                if (progress == null) return@apply
                // A Live Update on Android 16 and later: a chip in the status bar, and pinned to the lock screen.
                // Only for drills with an end, as Google asks. Earlier versions show a plain progress bar.
                setStyle(
                    NotificationCompat.ProgressStyle()
                        .setProgressSegments(List(progress.sets) { NotificationCompat.ProgressStyle.Segment(progress.perSet) })
                        .setProgress(progress.done)
                )
                setShortCriticalText(progress.chip)
                setRequestPromotedOngoing(true)
            }
            .apply {
                packageManager.getLaunchIntentForPackage(packageName)?.let { launch ->
                    setContentIntent(
                        PendingIntent.getActivity(
                            this@DrillService, REQUEST_CODE, launch,
                            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                        )
                    )
                }
            }
            .build()
    }

    private fun action(name: String, offset: Int): PendingIntent = PendingIntent.getBroadcast(
        this, REQUEST_CODE + offset, Intent(name).setPackage(packageName),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    private companion object {
        const val CHANNEL_ID = "running_drill"
        const val NOTIFICATION_ID = 3002
        const val REQUEST_CODE = 2101
        const val ACTION_TOGGLE_PAUSE = "com.example.badmintonbuddy.drill.TOGGLE_PAUSE"
        const val ACTION_END = "com.example.badmintonbuddy.drill.END"
    }
}
