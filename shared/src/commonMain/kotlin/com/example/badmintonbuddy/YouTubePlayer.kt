package com.example.badmintonbuddy

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/** Plays one YouTube video in the page. Needs a connection. */
@Composable
expect fun YouTubePlayer(videoId: String, title: String, modifier: Modifier = Modifier)
