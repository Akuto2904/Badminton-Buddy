package com.example.badmintonbuddy

import platform.Foundation.NSDate
import platform.Foundation.NSTimeZone
import platform.Foundation.dateWithTimeIntervalSince1970
import platform.Foundation.localTimeZone

actual fun localUtcOffsetMillis(): Long =
    NSTimeZone.localTimeZone.secondsFromGMTForDate(NSDate()) * 1000L

actual fun localUtcOffsetMillisAt(utcMillis: Long): Long =
    NSTimeZone.localTimeZone.secondsFromGMTForDate(NSDate.dateWithTimeIntervalSince1970(utcMillis / 1000.0)) * 1000L
