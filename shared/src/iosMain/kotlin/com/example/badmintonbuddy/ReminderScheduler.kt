package com.example.badmintonbuddy

import platform.Foundation.NSDateComponents
import platform.UserNotifications.UNAuthorizationOptionAlert
import platform.UserNotifications.UNAuthorizationOptionSound
import platform.UserNotifications.UNCalendarNotificationTrigger
import platform.UserNotifications.UNMutableNotificationContent
import platform.UserNotifications.UNNotificationRequest
import platform.UserNotifications.UNNotificationSound
import platform.UserNotifications.UNUserNotificationCenter

actual object NotificationPermissionHelper {
    actual fun requestPermissionIfNeeded() {
        UNUserNotificationCenter.currentNotificationCenter()
            .requestAuthorizationWithOptions(
                options = UNAuthorizationOptionAlert or UNAuthorizationOptionSound,
                completionHandler = { _, _ -> }
            )
    }

    /** iOS has no drill notification, so there is nothing to warn about. */
    actual fun isAllowed(): Boolean = true
}

actual object ReminderScheduler {
    private const val IDENTIFIER = "badminton_buddy_weekly_reminder"
    private const val PLAN_IDENTIFIER = "badminton_buddy_plan_reminder_"

    actual fun setDailyReminderEnabled(
        enabled: Boolean,
        hourOfDay: Int,
        minute: Int
    ) {
        val center = UNUserNotificationCenter.currentNotificationCenter()
        center.removePendingNotificationRequestsWithIdentifiers(listOf(IDENTIFIER))
        if (!enabled) return

        val content = UNMutableNotificationContent().apply {
            setTitle("Badminton Buddy — Daily Training")
            setBody("Time for your daily footwork or technique session.")
            setSound(UNNotificationSound.defaultSound())
        }
        val components = NSDateComponents().apply {
            hour = hourOfDay.coerceIn(0, 23).toLong()
            this.minute = minute.coerceIn(0, 59).toLong()
        }
        val trigger = UNCalendarNotificationTrigger.triggerWithDateMatchingComponents(
            dateComponents = components,
            repeats = true
        )
        val request = UNNotificationRequest.requestWithIdentifier(
            identifier = IDENTIFIER,
            content = content,
            trigger = trigger
        )
        center.addNotificationRequest(request, withCompletionHandler = null)
    }

    /** One weekly notification for each chosen day. It can't tell that a day's session is already done. */
    actual fun setPlanReminder(reminder: PlanReminder?) {
        val center = UNUserNotificationCenter.currentNotificationCenter()
        center.removePendingNotificationRequestsWithIdentifiers((0..6).map { PLAN_IDENTIFIER + it })
        reminder?.weekdays?.forEach { day ->
            val content = UNMutableNotificationContent().apply {
                setTitle("Your training plan")
                setBody(reminder.text)
                setSound(UNNotificationSound.defaultSound())
            }
            val components = NSDateComponents().apply {
                // Here Sunday is 1.
                weekday = ((day + 1) % 7 + 1).toLong()
                hour = (reminder.minuteOfDay / 60).toLong()
                minute = (reminder.minuteOfDay % 60).toLong()
            }
            val trigger = UNCalendarNotificationTrigger.triggerWithDateMatchingComponents(components, repeats = true)
            center.addNotificationRequest(
                UNNotificationRequest.requestWithIdentifier(PLAN_IDENTIFIER + day, content, trigger),
                withCompletionHandler = null
            )
        }
    }
}
