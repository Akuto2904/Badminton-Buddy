package com.example.badmintonbuddy

internal actual fun logWarning(tag: String, message: String) {
    println("$tag: $message")
}
