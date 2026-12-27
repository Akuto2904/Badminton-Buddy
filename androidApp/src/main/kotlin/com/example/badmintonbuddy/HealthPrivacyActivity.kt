package com.example.badmintonbuddy

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge

/** Shows how the app uses Health Connect, with the full privacy policy. Opened by Health Connect or Android. */
class HealthPrivacyActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent { HealthPrivacyScreen(onClose = ::finish) }
    }
}
