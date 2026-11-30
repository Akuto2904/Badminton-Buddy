package com.example.badmintonbuddy

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable

/** iOS fallback: backup, restore and CSV export aren't implemented yet. */
@Composable
actual fun BackupRestoreSection() {
    Text("Backup is available on Android", style = MaterialTheme.typography.bodyMedium)
}

/** iOS has no automatic backup snapshot yet. */
actual suspend fun refreshAutoBackupNow() {}
