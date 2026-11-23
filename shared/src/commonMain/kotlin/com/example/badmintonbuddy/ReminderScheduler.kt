package com.example.badmintonbuddy

expect object ReminderScheduler {
    fun setDailyReminderEnabled(
        enabled: Boolean,
        hourOfDay: Int = 18,
        minute: Int = 0
    )
}

expect object NotificationPermissionHelper {
    fun requestPermissionIfNeeded()
}
