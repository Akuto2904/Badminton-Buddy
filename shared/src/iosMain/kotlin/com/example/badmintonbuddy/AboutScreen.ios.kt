package com.example.badmintonbuddy

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import platform.Foundation.NSBundle

@Composable
internal actual fun rememberAppVersion(): String = remember {
    val info = NSBundle.mainBundle.infoDictionary
    val name = info?.get("CFBundleShortVersionString") as? String
    val build = info?.get("CFBundleVersion") as? String
    when {
        name == null -> ""
        build == null -> name
        else -> "$name ($build)"
    }
}
