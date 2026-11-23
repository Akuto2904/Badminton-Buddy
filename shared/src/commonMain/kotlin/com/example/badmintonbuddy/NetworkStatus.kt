package com.example.badmintonbuddy

import androidx.compose.runtime.Composable

/** True while the device has an internet connection; recomposes when connectivity changes. */
@Composable
expect fun rememberIsOnline(): Boolean
