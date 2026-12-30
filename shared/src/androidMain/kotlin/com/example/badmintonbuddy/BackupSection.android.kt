package com.example.badmintonbuddy

import android.content.ActivityNotFoundException
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

/** What the section is doing right now; at most one dialog shows at a time. */
private sealed interface BackupPhase {
    data object Idle : BackupPhase
    data object AskExportPassword : BackupPhase
    data class Exporting(val title: String, val cancellable: Boolean) : BackupPhase
    data class AskRestorePassword(val uri: Uri, val error: String? = null) : BackupPhase
    data class Preview(val prepared: PreparedRestore) : BackupPhase
}

@Composable
actual fun BackupRestoreSection() {
    val scope = rememberCoroutineScope()
    var phase by remember { mutableStateOf<BackupPhase>(BackupPhase.Idle) }
    var estimate by remember { mutableStateOf<BackupEstimate?>(null) }
    var message by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
    var job by remember { mutableStateOf<Job?>(null) }
    var pendingPassword by remember { mutableStateOf<String?>(null) }
    val progress = remember { MutableStateFlow(BackupProgress("Starting")) }
    val currentProgress by progress.collectAsState()
    val restores by AppDataEvents.restores.collectAsState()
    val latestPhase by rememberUpdatedState(phase)

    LaunchedEffect(restores) {
        estimate = runCatching { AndroidBackup.estimate() }.getOrNull()
    }
    // Leaving Settings during a preview must not leave staged clips behind.
    DisposableEffect(Unit) {
        onDispose { (latestPhase as? BackupPhase.Preview)?.let { AndroidBackup.discard(it.prepared) } }
    }

    fun fail(e: Throwable) {
        message = when (e) {
            is CancellationException -> "Cancelled. Nothing was saved." to false
            is BackupException -> e.message to true
            else -> "Something went wrong: ${e.message ?: "unknown error"}" to true
        }
    }

    fun run(title: String, cancellable: Boolean, block: suspend () -> Unit) {
        message = null
        progress.value = BackupProgress("$title…")
        phase = BackupPhase.Exporting(title, cancellable)
        job = scope.launch {
            try {
                block()
            } catch (e: Throwable) {
                if (phase is BackupPhase.Exporting) phase = BackupPhase.Idle
                fail(e)
            } finally {
                job = null
            }
        }
    }

    val createBackup = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(BackupFormat.MIME_TYPE)) { uri ->
        val password = pendingPassword
        pendingPassword = null
        if (uri == null || password == null) return@rememberLauncherForActivityResult
        run("Exporting form videos", cancellable = true) {
            val manifest = AndroidBackup.export(uri, password, includeVideos = true) { progress.value = it }
            phase = BackupPhase.Idle
            message = "Exported ${manifest.counts.videos} form videos (with your training data)." to false
        }
    }

    val openBackup = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) phase = BackupPhase.AskRestorePassword(uri)
    }

    val createCsv = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(HistoryCsv.MIME_TYPE)) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        run("Exporting history", cancellable = false) {
            progress.value = BackupProgress("Writing drills.csv and matches.csv")
            AndroidBackup.exportCsv(uri)
            phase = BackupPhase.Idle
            message = "History exported (drills.csv and matches.csv in one ZIP)." to false
        }
    }

    fun launchSafely(action: () -> Unit) {
        try {
            action()
        } catch (e: ActivityNotFoundException) {
            message = "No app is available to choose a file." to true
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        // Automatic backup: nothing to manage, so this is read-only.
        Text(
            "Your training data is backed up automatically by your phone (form videos excluded).",
            style = MaterialTheme.typography.bodyLarge
        )
        Text(
            "Drills, matches, presets, patterns, bookmarks and settings are saved to your Google backup and come back " +
                "on their own when you install the app on a new phone or reinstall it. This needs Google backup " +
                "turned on in your phone's Settings (Settings › Google › Backup) and a screen lock, so Google can " +
                "encrypt the backup end to end.",
            style = MaterialTheme.typography.bodySmall
        )
        HorizontalDivider(Modifier.padding(vertical = 4.dp))
        Text("Optional: move form videos", style = MaterialTheme.typography.titleSmall)
        BackupActionRow(
            title = "Export form videos",
            subtitle = estimate?.let {
                if (it.videoCount == 0) "No form videos saved"
                else "${it.videoCount} videos, ${PracticeClipRules.formatSize(it.videoBytes)}, in a password-protected file"
            },
            enabled = job == null,
            onClick = { message = null; phase = BackupPhase.AskExportPassword }
        )
        BackupActionRow(
            title = "Import form videos",
            subtitle = "Open a .${BackupFormat.EXTENSION} file; adds what isn't on this phone and deletes nothing",
            enabled = job == null,
            onClick = { message = null; launchSafely { openBackup.launch(arrayOf("*/*")) } }
        )
        BackupActionRow(
            title = "Export history as CSV",
            subtitle = "drills.csv and matches.csv in one ZIP, for spreadsheets",
            enabled = job == null,
            onClick = { message = null; launchSafely { createCsv.launch(BackupFormat.defaultCsvFileName(AndroidBackup.today())) } }
        )
        message?.let { (text, isError) -> BackupStatusText(text, isError) }
    }

    when (val p = phase) {
        BackupPhase.Idle -> Unit
        BackupPhase.AskExportPassword -> BackupPasswordDialog(
            creating = true,
            error = null,
            onConfirm = { password ->
                pendingPassword = password
                phase = BackupPhase.Idle
                launchSafely { createBackup.launch(BackupFormat.defaultFileName(AndroidBackup.today())) }
            },
            onDismiss = { phase = BackupPhase.Idle }
        )
        is BackupPhase.Exporting -> BackupProgressDialog(
            title = p.title,
            progress = currentProgress,
            onCancel = if (p.cancellable) ({ job?.cancel() }) else null
        )
        is BackupPhase.AskRestorePassword -> BackupPasswordDialog(
            creating = false,
            error = p.error,
            onConfirm = { password ->
                val uri = p.uri
                message = null
                progress.value = BackupProgress("Opening the backup")
                phase = BackupPhase.Exporting("Checking backup", cancellable = true)
                job = scope.launch {
                    try {
                        val prepared = AndroidBackup.prepareRestore(uri, password) { progress.value = it }
                        phase = BackupPhase.Preview(prepared)
                    } catch (e: CancellationException) {
                        phase = BackupPhase.Idle
                        message = "Cancelled. Nothing was changed." to false
                    } catch (e: BackupException) {
                        // Wrong password / damaged file: ask again in place; other problems end the flow.
                        phase = if (e.message == BackupMessages.WRONG_PASSWORD_OR_DAMAGED) {
                            BackupPhase.AskRestorePassword(uri, e.message)
                        } else {
                            message = e.message to true
                            BackupPhase.Idle
                        }
                    } catch (e: Exception) {
                        phase = BackupPhase.Idle
                        fail(e)
                    } finally {
                        job = null
                    }
                }
            },
            onDismiss = { phase = BackupPhase.Idle }
        )
        is BackupPhase.Preview -> ImportVideosDialog(
            contents = p.prepared.contents,
            onImport = { restore(p.prepared, ::run, { phase = it }, { message = it }) },
            onDismiss = {
                AndroidBackup.discard(p.prepared)
                phase = BackupPhase.Idle
            }
        )
    }
}

@Composable
private fun ImportVideosDialog(contents: BackupContents, onImport: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Import form videos?") },
        text = {
            Text(
                "This file has ${contents.clips.size} form videos. Videos, drills, matches, presets and bookmarks " +
                    "that aren't on this phone yet are added; nothing is deleted and settings don't change.",
                style = MaterialTheme.typography.bodyMedium
            )
        },
        confirmButton = { TextButton(onClick = onImport) { Text("Import") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

private fun restore(
    prepared: PreparedRestore,
    run: (String, Boolean, suspend () -> Unit) -> Unit,
    setPhase: (BackupPhase) -> Unit,
    setMessage: (Pair<String, Boolean>?) -> Unit
) {
    // Not cancellable: the import is a single transaction that either fully happens or doesn't.
    run("Importing", false) {
        try {
            val plan = AndroidBackup.applyRestore(prepared, RestoreMode.MERGE, restoreSettings = false)
            setPhase(BackupPhase.Idle)
            setMessage(
                "Imported ${plan.clips.size} form videos" +
                    (if (plan.rowCount > 0) " and ${plan.rowCount} other items." else ".") to false
            )
        } finally {
            AndroidBackup.discard(prepared)
        }
    }
}
