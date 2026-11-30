package com.example.badmintonbuddy

import android.content.ActivityNotFoundException
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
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
import androidx.compose.ui.Alignment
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
    var includeVideos by remember { mutableStateOf(true) }
    var estimate by remember { mutableStateOf<BackupEstimate?>(null) }
    var message by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
    var job by remember { mutableStateOf<Job?>(null) }
    var pendingPassword by remember { mutableStateOf<String?>(null) }
    val progress = remember { MutableStateFlow(BackupProgress("Starting")) }
    val currentProgress by progress.collectAsState()
    val lastBackup by SettingsRepository.lastBackupMillis.collectAsState()
    val restores by AppDataEvents.restores.collectAsState()
    val latestPhase by rememberUpdatedState(phase)

    LaunchedEffect(restores, lastBackup) {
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
        val videos = includeVideos
        run("Backing up", cancellable = true) {
            val manifest = AndroidBackup.export(uri, password, videos) { progress.value = it }
            phase = BackupPhase.Idle
            val c = manifest.counts
            message = "Backup saved: ${c.drills} drills, ${c.matches} matches, ${c.presets} presets, " +
                "${c.bookmarks} bookmarks, ${c.videos} form videos." to false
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
        Text(
            "Save everything to a password-protected file you keep (Downloads, Google Drive…). " +
                "Restore it on this or a new phone — no account needed.",
            style = MaterialTheme.typography.bodyMedium
        )
        BackupActionRow(
            title = "Back up now",
            subtitle = estimate?.let { backupSizeEstimateLabel(it.dataBytes, it.videoBytes) },
            enabled = job == null,
            onClick = { message = null; phase = BackupPhase.AskExportPassword }
        )
        Row(
            Modifier.switchRow(value = includeVideos, enabled = job == null) { includeVideos = it },
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f).padding(end = 12.dp)) {
                Text("Include form videos", style = MaterialTheme.typography.bodyLarge)
                estimate?.let {
                    Text(
                        if (it.videoCount == 0) "No form videos saved" else "${it.videoCount} videos, ${PracticeClipRules.formatSize(it.videoBytes)}",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
            Switch(checked = includeVideos, onCheckedChange = null, enabled = job == null)
        }
        HorizontalDivider()
        BackupActionRow(
            title = "Restore from backup",
            subtitle = "Open a .${BackupFormat.EXTENSION} file and choose Merge or Replace",
            enabled = job == null,
            onClick = { message = null; launchSafely { openBackup.launch(arrayOf("*/*")) } }
        )
        BackupActionRow(
            title = "Export history as CSV",
            subtitle = "drills.csv and matches.csv in one ZIP, for spreadsheets",
            enabled = job == null,
            onClick = { message = null; launchSafely { createCsv.launch(BackupFormat.defaultCsvFileName(AndroidBackup.today())) } }
        )
        BackupStatusText("Last backup: " + (lastBackup?.let(PracticeClipStore::formatDate) ?: "Never"))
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
        is BackupPhase.Preview -> RestorePreviewDialog(
            contents = p.prepared.contents,
            fileBytes = p.prepared.fileBytes,
            formatDate = PracticeClipStore::formatDate,
            onMerge = { restoreSettings -> restore(p.prepared, RestoreMode.MERGE, restoreSettings, ::run, { phase = it }, { message = it }) },
            onReplace = { restore(p.prepared, RestoreMode.REPLACE, true, ::run, { phase = it }, { message = it }) },
            onDismiss = {
                AndroidBackup.discard(p.prepared)
                phase = BackupPhase.Idle
            }
        )
    }
}

private fun restore(
    prepared: PreparedRestore,
    mode: RestoreMode,
    restoreSettings: Boolean,
    run: (String, Boolean, suspend () -> Unit) -> Unit,
    setPhase: (BackupPhase) -> Unit,
    setMessage: (Pair<String, Boolean>?) -> Unit
) {
    // Not cancellable: the restore is a single transaction that either fully happens or doesn't.
    run("Restoring", false) {
        try {
            val plan = AndroidBackup.applyRestore(prepared, mode, restoreSettings)
            setPhase(BackupPhase.Idle)
            setMessage(
                "Restored ${plan.drills.size} drills, ${plan.matches.size} matches, ${plan.presets.size} presets, " +
                    "${plan.bookmarks.size} bookmarks and ${plan.clips.size} form videos" +
                    (if (plan.settings != null) ", plus settings." else ".") to false
            )
        } finally {
            AndroidBackup.discard(prepared)
        }
    }
}
