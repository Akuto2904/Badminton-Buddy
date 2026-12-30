package com.example.badmintonbuddy

import android.app.PendingIntent
import android.content.Context
import android.content.Intent

/** Notifications open the app on a tab. The tab's name travels in the intent, and [TabRequests] hands it to the app. */
object TabIntents {
    private const val EXTRA_TAB = "com.example.badmintonbuddy.TAB"

    /** What tapping a notification does. Give each notification its own [requestCode], or they share one tab. */
    internal fun opening(context: Context, tab: AppTab, requestCode: Int): PendingIntent? {
        val launch = context.packageManager.getLaunchIntentForPackage(context.packageName) ?: return null
        // Without these an app that is already open only comes to the front, and never hears which tab.
        launch.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP).putExtra(EXTRA_TAB, tab.name)
        return PendingIntent.getActivity(context, requestCode, launch, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    /** Call from the activity's onCreate, unless it is being restored, and from onNewIntent. */
    fun receive(intent: Intent?) {
        // Reopened from the recent apps list: Android sends the notification's old intent again.
        if (intent == null || intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return
        AppTab.fromName(intent.getStringExtra(EXTRA_TAB))?.let(TabRequests::request)
    }
}
