package com.example.badmintonbuddy

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.tooling.preview.Preview

/**
 * Single-activity entry point for the Android target.
 *
 * Enables edge-to-edge rendering and hosts the shared [App] composable
 * which provides the tabs and all screens.
 */
class MainActivity : ComponentActivity() {
    private val notificationPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            NotificationPermissionHelper.handlePermissionResult(granted)
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        AndroidAppContext.attach(this, notificationPermissionLauncher)
        DatabaseProvider.init(createDatabaseDriverFactory(applicationContext))
        // Restores the automatic backup on a fresh install (off the main thread), then keeps it fresh.
        AutoBackup.start(applicationContext)
        // Notes drill times, and writes finished workouts if the player turned Health Connect on.
        HealthConnect.start(applicationContext)
        SharedCardFiles.clearAtStart(applicationContext)
        ReminderScheduler.setDailyReminderEnabled(SettingsRepository.remindersEnabled.value)
        TrainingPlanSession.startReminders()
        if (savedInstanceState == null) TabIntents.receive(intent)
        setContent {
            val dark = appIsDark()
            LaunchedEffect(dark) { matchSystemBarsTo(dark) }
            App(youtubeApiKey = BuildConfig.YOUTUBE_API_KEY)
        }
    }

    /** A notification was tapped while the app was open. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        TabIntents.receive(intent)
    }

    /**
     * The app draws behind the system bars and can be set to light or dark, so the bar icons must follow the
     * app's theme. By default they follow the phone's, which leaves them unreadable when the two differ.
     */
    private fun matchSystemBarsTo(darkTheme: Boolean) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { darkTheme },
            navigationBarStyle = SystemBarStyle.auto(NAV_SCRIM_LIGHT, NAV_SCRIM_DARK) { darkTheme }
        )
    }

    override fun onStop() {
        AutoBackup.onAppBackgrounded()
        super.onStop()
    }

    override fun onDestroy() {
        AndroidAppContext.detach(this)
        super.onDestroy()
    }

    private companion object {
        /** Translucent backing for three-button navigation (the same values enableEdgeToEdge uses by default). */
        val NAV_SCRIM_LIGHT = Color.argb(0xE6, 0xFF, 0xFF, 0xFF)
        val NAV_SCRIM_DARK = Color.argb(0x80, 0x1B, 0x1B, 0x1B)
    }
}

/** Android Studio preview for the shared [App] composable. */
@Preview
@Composable
fun AppAndroidPreview() {
    App()
}
