package com.example.badmintonbuddy

import java.util.TimeZone

actual fun localUtcOffsetMillis(): Long =
    TimeZone.getDefault().getOffset(System.currentTimeMillis()).toLong()
