package com.example.badmintonbuddy

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import platform.UIKit.UIApplication

/** Disables the iOS idle timer while composed. */
@Composable
actual fun KeepScreenOn() {
    DisposableEffect(Unit) {
        val previous = UIApplication.sharedApplication.idleTimerDisabled
        UIApplication.sharedApplication.idleTimerDisabled = true
        onDispose { UIApplication.sharedApplication.idleTimerDisabled = previous }
    }
}
