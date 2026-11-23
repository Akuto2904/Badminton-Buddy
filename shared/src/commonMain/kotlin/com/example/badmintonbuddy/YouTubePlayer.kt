package com.example.badmintonbuddy

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

@Composable
expect fun YouTubePlayer(videoId: String, title: String, modifier: Modifier = Modifier)
