package com.example.badmintonbuddy

import androidx.compose.ui.window.ComposeUIViewController

fun MainViewController() = ComposeUIViewController {
    DatabaseProvider.init(createDatabaseDriverFactory())
    ReminderScheduler.setDailyReminderEnabled(SettingsRepository.remindersEnabled.value)
    TrainingPlanSession.startReminders()
    App()
}