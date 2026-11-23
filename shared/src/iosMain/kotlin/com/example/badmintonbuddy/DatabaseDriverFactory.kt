package com.example.badmintonbuddy

import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.native.NativeSqliteDriver
import com.example.badmintonbuddy.db.BadmintonDatabase
import platform.Foundation.NSDate
import platform.Foundation.timeIntervalSince1970

private class IosDatabaseDriverFactory : DatabaseDriverFactory {
    override fun createDriver(): SqlDriver =
        NativeSqliteDriver(BadmintonDatabase.Schema, "badminton.db")
}

@Suppress("UNUSED_PARAMETER")
actual fun createDatabaseDriverFactory(context: Any?): DatabaseDriverFactory =
    IosDatabaseDriverFactory()

actual fun currentTimeMillis(): Long =
    (NSDate().timeIntervalSince1970 * 1000).toLong()
