package com.example.badmintonbuddy

import androidx.compose.runtime.Composable

/** Result cards can't be shared on iOS yet. */
@Composable
actual fun rememberCardSharer(): CardSharer? = null
