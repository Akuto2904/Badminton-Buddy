package com.example.badmintonbuddy

import android.content.Context
import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.android.AndroidSqliteDriver
import com.example.badmintonbuddy.db.BadmintonDatabase

private class AndroidDatabaseDriverFactory(
    private val context: Context
) : DatabaseDriverFactory {
    override fun createDriver(): SqlDriver =
        AndroidSqliteDriver(BadmintonDatabase.Schema, context, "badminton.db")
}

actual fun createDatabaseDriverFactory(context: Any?): DatabaseDriverFactory {
    val androidContext = context as? Context
        ?: error("Android Context is required to create the SQLDelight driver.")
    return AndroidDatabaseDriverFactory(androidContext)
}

actual fun currentTimeMillis(): Long = System.currentTimeMillis()
