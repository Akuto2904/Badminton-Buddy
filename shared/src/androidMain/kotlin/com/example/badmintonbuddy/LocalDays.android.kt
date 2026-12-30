package com.example.badmintonbuddy

import java.text.DateFormat
import java.util.Date
import java.util.TimeZone

actual fun localUtcOffsetMillis(): Long =
    TimeZone.getDefault().getOffset(System.currentTimeMillis()).toLong()

actual fun localUtcOffsetMillisAt(utcMillis: Long): Long =
    TimeZone.getDefault().getOffset(utcMillis).toLong()

actual fun formatDateTime(utcMillis: Long): String =
    DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(utcMillis))
