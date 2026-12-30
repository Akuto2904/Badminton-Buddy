package com.example.badmintonbuddy

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable

/** Health Connect only exists on Android. */
@Composable
actual fun HealthConnectSection() {
    Text("Saving workouts to Health Connect is available on Android", style = MaterialTheme.typography.bodyMedium)
}
