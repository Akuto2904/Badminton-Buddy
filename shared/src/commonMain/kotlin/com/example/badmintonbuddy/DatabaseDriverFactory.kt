package com.example.badmintonbuddy

import app.cash.sqldelight.db.SqlDriver

/** Opens the app's SQLite database on each platform. */
interface DatabaseDriverFactory {
    fun createDriver(): SqlDriver
}

/** [context] is the Android context; iOS needs none. */
expect fun createDatabaseDriverFactory(context: Any? = null): DatabaseDriverFactory

/** The time now, in UTC milliseconds since 1970. */
expect fun currentTimeMillis(): Long
