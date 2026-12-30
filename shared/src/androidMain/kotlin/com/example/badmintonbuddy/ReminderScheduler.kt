package com.example.badmintonbuddy

import android.Manifest
import android.app.AlarmManager
import android.app.AlertDialog
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings as AndroidSystemSettings
import androidx.activity.ComponentActivity
import androidx.activity.result.ActivityResultLauncher
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import java.util.Calendar

object AndroidAppContext {
    var applicationContext: Context? = null
        private set
    var activity: ComponentActivity? = null
        private set
    var permissionLauncher: ActivityResultLauncher<String>? = null
        private set

    fun attach(
        activity: ComponentActivity,
        permissionLauncher: ActivityResultLauncher<String>
    ) {
        applicationContext = activity.applicationContext
        // Voice scoring mutes its beep stream briefly; undo that if the last process died mid-mute.
        BeepMuter.recoverLeftoverMute(activity.applicationContext)
        this.activity = activity
        this.permissionLauncher = permissionLauncher
    }

    fun detach(activity: ComponentActivity) {
        if (this.activity === activity) {
            this.activity = null
            permissionLauncher = null
        }
    }
}

actual object NotificationPermissionHelper {
    private const val PREFS_NAME = "notification_permission_state"
    private const val KEY_REQUESTED = "post_notifications_requested"
    private const val PERMISSION = "android.permission.POST_NOTIFICATIONS"
    private var requestInProgress = false

    actual fun requestPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return

        val activity = AndroidAppContext.activity ?: return
        if (ContextCompat.checkSelfPermission(activity, PERMISSION) == PackageManager.PERMISSION_GRANTED) {
            return
        }
        if (requestInProgress) return

        val wasRequested = activity
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_REQUESTED, false)

        when {
            activity.shouldShowRequestPermissionRationale(PERMISSION) -> showRationale(activity)
            wasRequested -> showSettingsPrompt(activity)
            else -> launchPermissionRequest(activity)
        }
    }

    actual fun isAllowed(): Boolean {
        val context = AndroidAppContext.applicationContext ?: return true
        return NotificationManagerCompat.from(context).areNotificationsEnabled()
    }

    private fun showRationale(activity: ComponentActivity) {
        AlertDialog.Builder(activity)
            .setTitle("Allow notifications")
            .setMessage("Badminton Buddy uses notifications for daily practice reminders, and for the Pause and End buttons while a drill runs.")
            .setNegativeButton("Not now", null)
            .setPositiveButton("Continue") { _, _ -> launchPermissionRequest(activity) }
            .show()
    }

    private fun launchPermissionRequest(activity: ComponentActivity) {
        val launcher = AndroidAppContext.permissionLauncher ?: return
        requestInProgress = true
        activity.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_REQUESTED, true)
            .apply()
        launcher.launch(PERMISSION)
    }

    fun handlePermissionResult(granted: Boolean) {
        requestInProgress = false
        if (granted || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return

        val activity = AndroidAppContext.activity ?: return
        if (!activity.shouldShowRequestPermissionRationale(PERMISSION)) {
            showSettingsPrompt(activity)
        }
    }

    private fun showSettingsPrompt(activity: ComponentActivity) {
        AlertDialog.Builder(activity)
            .setTitle("Notifications are turned off")
            .setMessage("Allow notifications in system settings to receive daily practice reminders and to control a running drill from the lock screen.")
            .setNegativeButton("Not now", null)
            .setPositiveButton("Open settings") { _, _ ->
                val intent = Intent(
                    AndroidSystemSettings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.fromParts("package", activity.packageName, null)
                )
                activity.startActivity(intent)
            }
            .show()
    }
}

actual object ReminderScheduler {
    // Reminders are daily. The persisted channel/prefs IDs keep their original "weekly" names on
    // purpose, so existing installs keep their saved schedule and notification channel settings.
    private const val CHANNEL_ID = "badminton_weekly_reminders"
    private const val PREFS_NAME = "weekly_reminder_schedule"
    private const val KEY_ENABLED = "enabled"
    private const val KEY_HOUR_OF_DAY = "hour_of_day"
    private const val KEY_MINUTE = "minute"
    private const val REQUEST_CODE = 2001
    private const val NOTIFICATION_ID = 3001
    private const val PLAN_REQUEST_CODE = 2002
    private const val PLAN_NOTIFICATION_ID = 3002
    /** The shortest window Android allows. */
    private const val PLAN_WINDOW_MILLIS = 10L * 60L * 1000L
    const val PLAN_ACTION = "com.example.badmintonbuddy.PLAN_REMINDER"
    private const val KEY_PLAN_DAYS = "plan_weekdays"
    private const val KEY_PLAN_MINUTE = "plan_minute_of_day"
    private const val KEY_PLAN_TEXT = "plan_text"
    private const val KEY_PLAN_LAST_DAY = "plan_last_session_day"
    private const val DELIVERY_WINDOW_MILLIS = 60L * 60L * 1000L

    actual fun setDailyReminderEnabled(
        enabled: Boolean,
        hourOfDay: Int,
        minute: Int
    ) {
        val context = AndroidAppContext.applicationContext ?: return
        val safeHour = hourOfDay.coerceIn(0, 23)
        val safeMinute = minute.coerceIn(0, 59)
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_ENABLED, enabled)
            .putInt(KEY_HOUR_OF_DAY, safeHour)
            .putInt(KEY_MINUTE, safeMinute)
            .apply()

        val manager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val pendingIntent = reminderPendingIntent(context)
        if (!enabled) {
            manager.cancel(pendingIntent)
            return
        }

        createNotificationChannel(context)
        scheduleNext(context, safeHour, safeMinute)
    }

    actual fun setPlanReminder(reminder: PlanReminder?) {
        val context = AndroidAppContext.applicationContext ?: return
        // Kept outside the database, so the alarm can be set again without opening it.
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit().apply {
            listOf(KEY_PLAN_DAYS, KEY_PLAN_MINUTE, KEY_PLAN_TEXT, KEY_PLAN_LAST_DAY).forEach(::remove)
            if (reminder != null) {
                putString(KEY_PLAN_DAYS, PlanSchedule.encodeWeekdays(reminder.weekdays))
                putInt(KEY_PLAN_MINUTE, reminder.minuteOfDay)
                putString(KEY_PLAN_TEXT, reminder.text)
                reminder.lastSessionDay?.let { putLong(KEY_PLAN_LAST_DAY, it) }
            }
        }.apply()
        schedulePlan(context, reminder)
    }

    private fun savedPlanReminder(context: Context): PlanReminder? {
        val preferences = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return PlanReminder(
            weekdays = PlanSchedule.decodeWeekdays(preferences.getString(KEY_PLAN_DAYS, null) ?: return null),
            minuteOfDay = preferences.getInt(KEY_PLAN_MINUTE, 18 * 60),
            text = preferences.getString(KEY_PLAN_TEXT, null).orEmpty(),
            lastSessionDay = preferences.getLong(KEY_PLAN_LAST_DAY, Long.MIN_VALUE).takeIf { it != Long.MIN_VALUE }
        )
    }

    private fun schedulePlan(context: Context, reminder: PlanReminder?) {
        val manager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            PLAN_REQUEST_CODE,
            Intent(context, DailyReminderReceiver::class.java).setAction(PLAN_ACTION),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val at = reminder?.let { PlanSchedule.nextReminderMillis(System.currentTimeMillis(), it, UtcOffsetAt.device) }
        if (at == null) {
            manager.cancel(pendingIntent)
            return
        }
        createNotificationChannel(context)
        manager.setWindow(AlarmManager.RTC_WAKEUP, at, PLAN_WINDOW_MILLIS, pendingIntent)
    }

    fun showPlanReminderAndScheduleNext(context: Context) {
        val reminder = savedPlanReminder(context) ?: return
        createNotificationChannel(context)
        postReminder(context, PLAN_NOTIFICATION_ID, "Your training plan", reminder.text)
        schedulePlan(context, reminder)
    }

    fun rescheduleAfterBoot(context: Context) {
        savedPlanReminder(context)?.let { schedulePlan(context, it) }
        val preferences = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        if (!preferences.getBoolean(KEY_ENABLED, false)) return
        scheduleNext(
            context,
            preferences.getInt(KEY_HOUR_OF_DAY, 18),
            preferences.getInt(KEY_MINUTE, 0)
        )
    }

    fun showReminderAndScheduleNext(context: Context) {
        val preferences = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        if (!preferences.getBoolean(KEY_ENABLED, false)) return
        createNotificationChannel(context)
        postReminder(context, NOTIFICATION_ID, "Badminton Buddy — Daily Training", "Time for your daily footwork or technique session.")
        scheduleNext(
            context,
            preferences.getInt(KEY_HOUR_OF_DAY, 18),
            preferences.getInt(KEY_MINUTE, 0)
        )
    }

    private fun scheduleNext(context: Context, hour: Int, minute: Int) {
        val now = System.currentTimeMillis()
        val target = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            if (timeInMillis <= now) add(Calendar.DAY_OF_YEAR, 1)
        }

        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        alarmManager.setWindow(
            AlarmManager.RTC_WAKEUP,
            target.timeInMillis,
            DELIVERY_WINDOW_MILLIS,
            reminderPendingIntent(context)
        )
    }

    private fun reminderPendingIntent(context: Context): PendingIntent {
        val intent = Intent(context, DailyReminderReceiver::class.java)
        return PendingIntent.getBroadcast(
            context,
            REQUEST_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun createNotificationChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Daily Training Reminders",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Daily reminders to practise badminton."
            }
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.createNotificationChannel(channel)
        }
    }

    private fun postReminder(context: Context, id: Int, title: String, text: String) {
        if (
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }

        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val launchIntent = context.packageManager.getLaunchIntentForPackage(context.packageName)
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_popup_reminder)
            .setContentTitle(title)
            .setContentText(text)
            .setAutoCancel(true)
            .apply {
                if (launchIntent != null) {
                    val contentIntent = PendingIntent.getActivity(
                        context,
                        REQUEST_CODE + 1,
                        launchIntent,
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                    )
                    setContentIntent(contentIntent)
                }
            }
            .build()

        try {
            manager.notify(id, notification)
        } catch (_: SecurityException) {
            // Permission may have been revoked after the check.
        }
    }
}

class DailyReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == ReminderScheduler.PLAN_ACTION) ReminderScheduler.showPlanReminderAndScheduleNext(context)
        else ReminderScheduler.showReminderAndScheduleNext(context)
    }
}

class ReminderBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED) {
            ReminderScheduler.rescheduleAfterBoot(context)
        }
    }
}
