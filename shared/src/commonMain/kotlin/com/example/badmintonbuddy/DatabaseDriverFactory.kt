package com.example.badmintonbuddy

import app.cash.sqldelight.db.SqlDriver

interface DatabaseDriverFactory {
    fun createDriver(): SqlDriver
}

expect fun createDatabaseDriverFactory(context: Any? = null): DatabaseDriverFactory

expect fun currentTimeMillis(): Long
