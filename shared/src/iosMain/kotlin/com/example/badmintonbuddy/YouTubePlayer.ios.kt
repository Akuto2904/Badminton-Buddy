package com.example.badmintonbuddy

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

@Composable
actual fun YouTubePlayer(videoId: String, title: String, modifier: Modifier) {
    Text("In-app YouTube playback is currently available on Android.", modifier = modifier)
}
