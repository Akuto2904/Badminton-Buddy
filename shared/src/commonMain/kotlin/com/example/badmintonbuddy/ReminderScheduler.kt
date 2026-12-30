package com.example.badmintonbuddy

/** Turns the daily practice reminder on and off. */
expect object ReminderScheduler {
    fun setDailyReminderEnabled(
        enabled: Boolean,
        hourOfDay: Int = 18,
        minute: Int = 0
    )
}

/** Checks and asks for permission to show notifications. */
expect object NotificationPermissionHelper {
    fun requestPermissionIfNeeded()

    /** Whether notifications can be shown (the drill notification holds Pause and End). */
    fun isAllowed(): Boolean
}
