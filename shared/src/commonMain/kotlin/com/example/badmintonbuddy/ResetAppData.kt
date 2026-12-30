package com.example.badmintonbuddy

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import kotlinx.coroutines.launch

/**
 * Erases everything the app stores on this device: training and match history, training plans, drill presets
 * and patterns, bookmarks, the tutorial cache, form videos and settings, plus the workouts it wrote to Health
 * Connect. Settings go last, because clearing them
 * turns onboarding back on, which is what sends the app back to the welcome screen. The automatic
 * backup snapshot is then rewritten (empty), so the next launch doesn't restore what was erased.
 */
suspend fun resetAllAppData() {
    TrainingPlanSession.runner.reset()
    DrillSession.controller.reset()
    DatabaseProvider.repository?.deleteAllData()
    ReminderScheduler.setPlanReminder(null)
    HealthExport.sync?.onAppDataReset()
    PracticeClipStore.deleteAll()
    SettingsRepository.resetAll()
    // Replace the automatic-backup snapshot now, so a relaunch can't restore the erased data.
    refreshAutoBackupNow()
}

/** "Reset all app data" button with a confirmation dialog. */
@Composable
fun ResetAppDataRow(onReset: () -> Unit) {
    var confirming by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    OutlinedButton(
        onClick = { error = null; confirming = true },
        modifier = Modifier.fillMaxWidth(),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)
    ) {
        Text("Reset all app data")
    }
    error?.let {
        Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
    }

    if (confirming) {
        val healthWorkouts = HealthExport.sync?.state?.value?.exported?.isNotEmpty() == true
        AlertDialog(
            onDismissRequest = { if (!busy) confirming = false },
            title = { Text("Reset all app data?") },
            text = {
                Text(
                    "This permanently deletes your training and match history, training plans, drill presets, patterns, bookmarks, " +
                        "form videos and settings from this device, then returns to the welcome screen. " +
                        (if (healthWorkouts) "Workouts it saved to Health Connect are deleted too. " else "") +
                        "This can't be undone.",
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                TextButton(
                    enabled = !busy,
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    onClick = {
                        scope.launch {
                            busy = true
                            val result = runCatching { resetAllAppData() }
                            busy = false
                            confirming = false
                            if (result.isSuccess) onReset() else error = "Couldn't reset everything. Try again."
                        }
                    }
                ) { Text(if (busy) "Resetting…" else "Reset") }
            },
            dismissButton = { TextButton(onClick = { confirming = false }, enabled = !busy) { Text("Cancel") } }
        )
    }
}
