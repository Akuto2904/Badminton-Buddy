package com.example.badmintonbuddy

import android.util.Log

/**
 * Logging must never throw: callers log inside error handlers (e.g. the drill engine logs, then ends the
 * drill). On the JVM host-test runtime android.util.Log is a stub that throws, so fall back to stdout.
 */
internal actual fun logWarning(tag: String, message: String) {
    try {
        Log.w(tag, message)
    } catch (_: RuntimeException) {
        println("$tag: $message")
    }
}
