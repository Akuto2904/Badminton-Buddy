package com.example.badmintonbuddy

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.view.Window
import android.view.WindowManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalView
import java.util.WeakHashMap

/**
 * Keeps the screen awake while this is composed, by setting `FLAG_KEEP_SCREEN_ON` on the activity's
 * window and clearing it on dispose. (Setting `View.keepScreenOn` instead left the flag stuck on: after
 * the app had been in the background, clearing the view's flag no longer reached the window — seen
 * on a Pixel 7.) Holds are counted per window, so two callers can't release each other's hold.
 */
@Composable
actual fun KeepScreenOn() {
    val view = LocalView.current
    DisposableEffect(view) {
        val window = view.context.findActivity()?.window
        if (window != null) {
            ScreenOnHolds.acquire(window)
            onDispose { ScreenOnHolds.release(window) }
        } else {
            val previous = view.keepScreenOn
            view.keepScreenOn = true
            onDispose { view.keepScreenOn = previous }
        }
    }
}

private object ScreenOnHolds {
    private val holds = WeakHashMap<Window, Int>()

    fun acquire(window: Window) {
        val count = holds[window] ?: 0
        holds[window] = count + 1
        if (count == 0) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    fun release(window: Window) {
        val count = holds[window] ?: return
        if (count <= 1) {
            holds.remove(window)
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            holds[window] = count - 1
        }
    }
}

internal tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
