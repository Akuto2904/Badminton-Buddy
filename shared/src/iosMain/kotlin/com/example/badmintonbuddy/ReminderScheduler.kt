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
}
