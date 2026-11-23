package com.example.badmintonbuddy

import android.os.Bundle
import androidx.fragment.app.FragmentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview

/**
 * Single-activity entry point for the Android target.
 *
 * Enables edge-to-edge rendering and hosts the shared [App] composable
 * which provides the bottom-navigation shell and all tab screens.
 */
class MainActivity : FragmentActivity() { // FragmentActivity is required by AndroidX BiometricPrompt
    private val notificationPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            NotificationPermissionHelper.handlePermissionResult(granted)
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        AndroidAppContext.attach(this, notificationPermissionLauncher)
        DatabaseProvider.init(createDatabaseDriverFactory(applicationContext))
        ReminderScheduler.setDailyReminderEnabled(SettingsRepository.remindersEnabled.value)
        setContent { App(youtubeApiKey = BuildConfig.YOUTUBE_API_KEY) }
    }

    override fun onDestroy() {
        AndroidAppContext.detach(this)
        super.onDestroy()
    }
}

/** Android Studio preview for the shared [App] composable. */
@Preview
@Composable
fun AppAndroidPreview() {
    App()
}
