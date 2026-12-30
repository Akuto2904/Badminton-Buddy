package com.example.badmintonbuddy

/** The daily practice reminder, and the reminder of the training plan on its chosen days. */
expect object ReminderScheduler {
    fun setDailyReminderEnabled(
        enabled: Boolean,
        hourOfDay: Int = 18,
        minute: Int = 0
    )

    /** Sets the training plan's reminder, replacing the one before it; null turns it off. */
    fun setPlanReminder(reminder: PlanReminder?)
}

/** Checks and asks for permission to show notifications. */
expect object NotificationPermissionHelper {
    fun requestPermissionIfNeeded()

    /** Whether notifications can be shown (the drill notification holds Pause and End). */
    fun isAllowed(): Boolean
}
