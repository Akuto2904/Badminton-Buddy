package com.example.badmintonbuddy

import androidx.compose.runtime.Composable

/**
 * Keeps the display awake for as long as this composable is in the composition, then restores the
 * normal screen timeout. No permission is needed on either platform.
 */
@Composable
expect fun KeepScreenOn()
