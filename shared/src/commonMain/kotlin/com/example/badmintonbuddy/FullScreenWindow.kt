package com.example.badmintonbuddy

import androidx.compose.runtime.Composable

/**
 * Hides the status and navigation bars while composed; a swipe from the edge shows them for a moment.
 * [sideways] also turns the screen on its side, even if the phone's rotation is locked. Does nothing on iOS.
 */
@Composable
internal expect fun FullScreenWindow(sideways: Boolean)
