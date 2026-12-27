package com.example.badmintonbuddy

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState

@Composable
private fun practiceClipsViewModel(): PracticeClipsViewModel =
    viewModel(key = "practice-clips") { PracticeClipsViewModel() }

@Composable
fun PracticeClipsScreen(
    onBack: () -> Unit,
    onOpenClip: (String) -> Unit,
    viewModel: PracticeClipsViewModel = practiceClipsViewModel()
) {
    // A restore from backup changes the clips behind this (activity-scoped) view model.
    val restores by AppDataEvents.restores.collectAsState()
    LaunchedEffect(restores) { if (restores > 0) viewModel.refresh() }
    val recorder = rememberClipRecorder(viewModel::onCaptureResult)
    val uploader = rememberClipUploader(viewModel::importUpload)

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item { ClipHeader(PRACTICE_CLIPS_DESTINATION, onBack) }
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Record or upload your form", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(
                        "Clips stay private on this device, encrypted, and never go to your gallery. " +
                            "Uploading makes an encrypted copy and leaves the original video untouched.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    listOfNotNull(recorder.unavailableReason, uploader.unavailableReason).distinct().forEach { reason ->
                        Text(reason, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
                    }
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (recorder.unavailableReason == null) {
                            Button(
                                enabled = !viewModel.busy,
                                onClick = {
                                    viewModel.onRecordingStarted()
                                    recorder.launch()
                                }
                            ) { Text(if (viewModel.busy && !viewModel.uploading) "Saving…" else "Record a clip") }
                        }
                        if (uploader.unavailableReason == null) {
                            OutlinedButton(
                                enabled = !viewModel.busy,
                                onClick = uploader.launch
                            ) { Text(if (viewModel.uploading) "Saving…" else "Upload a video") }
                        }
                    }
                }
            }
        }
        viewModel.message?.let { msg ->
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(msg, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                    TextButton(onClick = viewModel::dismissMessage) { Text("OK") }
                }
            }
        }
        if (viewModel.clips.isEmpty()) {
            item {
                Text(
                    "No clips yet. Record or upload a smash, serve or footwork pattern to review your technique.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        items(viewModel.clips, key = { it.id }) { clip ->
            Card(
                onClick = { onOpenClip(clip.id) },
                modifier = Modifier.fillMaxWidth().semantics {
                    onClick(label = "Open form video ${clip.title}") { onOpenClip(clip.id); true }
                }
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(clip.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        Text(clipSubtitle(clip), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    // Decorative chevron; the card's click label already describes the action.
                    Text(
                        "›",
                        modifier = Modifier.clearAndSetSemantics {},
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }
    }
}

@Composable
fun PracticeClipDetailScreen(
    clipId: String,
    onBack: () -> Unit,
    viewModel: PracticeClipsViewModel = practiceClipsViewModel()
) {
    val clip = viewModel.clip(clipId)
    var editing by rememberSaveable { mutableStateOf(false) }
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    var choosingOther by rememberSaveable { mutableStateOf(false) }
    var compareWithId by rememberSaveable { mutableStateOf<String?>(null) }
    val compareWith = compareWithId?.let(viewModel::clip)

    if (clip != null && compareWith != null) {
        // Back leaves the comparison for this clip, not for the clip list.
        NavigationBackHandler(
            state = rememberNavigationEventState(NavigationEventInfo.None),
            isBackEnabled = true,
            onBackCompleted = { compareWithId = null }
        )
        ClipCompareScreen(clip, compareWith, onClose = { compareWithId = null })
        return
    }

    if (clip == null) {
        Column(
            Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            ClipHeader("Practice clip", onBack)
            if (viewModel.loaded) Text("This clip is no longer available.", style = MaterialTheme.typography.bodyLarge)
        }
        return
    }

    val others = viewModel.clips.filter { it.id != clip.id }
    ClipReviewScreen(
        clip = clip,
        onReviewChange = { viewModel.saveReview(clip.id, it) },
        message = viewModel.reviewMessage,
        header = { ClipHeader(clip.title, onBack) }
    ) {
        ControlSection("Compare") {
            Text(
                if (others.isEmpty()) "Record or upload another clip to compare it with this one."
                else "Play this clip in step with another one.",
                style = MaterialTheme.typography.bodyMedium
            )
            ControlButton("Compare with another clip", { choosingOther = true }, enabled = others.isNotEmpty())
        }
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(clipSubtitle(clip), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (clip.tag.isNotBlank()) {
                Text("Tag: ${clip.tag}", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            }
        }
        ControlRow {
            OutlinedButton(onClick = { editing = true }) { Text("Rename / tag") }
            OutlinedButton(onClick = { confirmDelete = true }) {
                Text("Delete", color = MaterialTheme.colorScheme.error)
            }
        }
    }

    if (choosingOther) {
        ComparePickerDialog(
            clips = others,
            onPick = {
                choosingOther = false
                compareWithId = it.id
            },
            onDismiss = { choosingOther = false }
        )
    }
    if (editing) {
        EditClipDialog(
            clip = clip,
            onDismiss = { editing = false },
            onSave = { title, tag ->
                viewModel.save(clip.id, title, tag)
                editing = false
            }
        )
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete clip?") },
            text = { Text("“${clip.title}” will be permanently removed from this device.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    viewModel.delete(clip.id, onDeleted = onBack)
                }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun EditClipDialog(clip: PracticeClip, onDismiss: () -> Unit, onSave: (String, String) -> Unit) {
    var title by rememberSaveable(clip.id) { mutableStateOf(clip.title) }
    var tag by rememberSaveable(clip.id) { mutableStateOf(clip.tag) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit clip") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it.take(PracticeClipRules.MAX_TITLE_LENGTH) },
                    label = { Text("Title") },
                    singleLine = true
                )
                OutlinedTextField(
                    value = tag,
                    onValueChange = { tag = it.take(PracticeClipRules.MAX_TAG_LENGTH) },
                    label = { Text("Drill / stroke tag (optional)") },
                    singleLine = true
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    PracticeClipRules.suggestedTags.forEach { suggestion ->
                        FilterChip(
                            selected = tag == suggestion,
                            onClick = { tag = if (tag == suggestion) "" else suggestion },
                            label = { Text(suggestion) }
                        )
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onSave(title, tag) }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun ClipHeader(title: String, onBack: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        AppBackButton(onClick = onBack)
        Text(title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
    }
}

internal fun clipSubtitle(clip: PracticeClip): String = buildList {
    add(clip.source.label)
    add(PracticeClipStore.formatDate(clip.createdAtMillis))
    if (clip.tag.isNotBlank()) add(clip.tag)
    if (clip.sizeBytes > 0) add(PracticeClipRules.formatSize(clip.sizeBytes))
}.joinToString(" • ")
