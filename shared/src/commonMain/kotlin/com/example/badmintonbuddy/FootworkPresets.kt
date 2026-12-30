package com.example.badmintonbuddy

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.badmintonbuddy.db.SavedDrillPreset

/**
 * Plain-language preset summary, e.g. "20 reps × 2 sets • 1.5 s between calls • 4 corners: Front-Left, …".
 * Unknown goal or direction names (from older data) are skipped rather than shown raw.
 */
internal fun drillPresetSummary(
    goalMode: String,
    targetReps: Long,
    targetDurationSeconds: Long,
    totalSets: Long,
    intervalSeconds: Double,
    directionsCsv: String,
    naming: CornerNaming = CornerNaming()
): String {
    val sets = if (totalSets == 1L) "1 set" else "$totalSets sets"
    val goal = when (runCatching { DrillGoalMode.valueOf(goalMode) }.getOrNull()) {
        DrillGoalMode.REPS -> "$targetReps reps × $sets"
        DrillGoalMode.TIME -> "${formatDuration(targetDurationSeconds.toInt())} × $sets"
        DrillGoalMode.CONTINUOUS -> "Endless"
        null -> sets
    }
    val directions = CourtDirection.decode(directionsCsv).distinct()
    val corners = when {
        directions.isEmpty() || directions.size == CourtDirection.entries.size -> "All ${CourtDirection.entries.size} corners"
        directions.size == 1 -> naming.name(directions.single())
        else -> "${directions.size} corners: " + directions.joinToString(", ") { naming.name(it) }
    }
    return "$goal • ${formatIntervalSeconds(intervalSeconds)} s between calls • $corners"
}

internal fun SavedDrillPreset.summary(naming: CornerNaming): String =
    drillPresetSummary(goalMode, targetReps, targetDurationSeconds, totalSets, intervalSeconds, directionsCsv, naming)

private fun DrillConfig.summary(naming: CornerNaming): String = drillPresetSummary(
    goalMode.name, targetReps.toLong(), targetDurationSeconds.toLong(), totalSets.toLong(), intervalSeconds.toDouble(),
    CourtDirection.encode(selectedDirections), naming
)

/** A saved setup in a list: tap to load it, with Remove (and Share, if given) behind "⋮", or Undo just after removing it. */
@Composable
internal fun SavedSetupRow(
    preset: SavedDrillPreset,
    naming: CornerNaming,
    removals: Removals<Long>,
    onLoad: () -> Unit,
    onShare: (() -> Unit)? = null
) {
    if (preset.id in removals.ids) {
        RemovedRow(preset.name, onUndo = { removals.undo(preset.id) })
    } else {
        PickRow(
            title = preset.name,
            detail = preset.summary(naming),
            pickLabel = "load this setup",
            actions = listOfNotNull(onShare?.let { "Share" to it }, "Remove" to { removals.remove(preset.id) }),
            onPick = onLoad
        )
    }
}

internal fun shareDestination(preset: SavedDrillPreset): String =
    shareDestination(SharedDrill.Preset(preset.name, preset.toDrillConfig()))

/** The player's saved setups, and saving the one on screen. Opens from the top of Footwork. */
@Composable
internal fun SavedSetupsSheet(
    presets: List<SavedDrillPreset>,
    current: DrillConfig,
    onSave: (name: String) -> Unit,
    onLoad: (SavedDrillPreset) -> Unit,
    onRemove: (Long) -> Unit,
    onShare: (SavedDrillPreset) -> Unit,
    onImport: () -> Unit,
    onDismiss: () -> Unit
) {
    val naming = cornerNaming()
    val removals = rememberRemovals(onRemove)
    var askingName by rememberSaveable { mutableStateOf(false) }
    AppSheet("Saved setups", onDismiss) {
        if (presets.isEmpty()) {
            item { MutedText("Nothing saved yet. Save the setup you have now to load it again in two taps.") }
        } else {
            item {
                RowsCard(presets) { preset ->
                    SavedSetupRow(preset, naming, removals, onLoad = { onLoad(preset) }, onShare = { onShare(preset) })
                }
            }
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedButton(onClick = { askingName = true }, modifier = Modifier.fillMaxWidth()) { Text("Save this setup") }
                MutedText(
                    current.summary(naming) + if (current.pattern == null) "" else ". The pattern isn't saved with it.",
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
        item { TextButton(onClick = onImport) { Text("Import a shared drill") } }
    }
    if (askingName) {
        SaveSetupDialog(
            onSave = {
                askingName = false
                onSave(it)
            },
            onDismiss = { askingName = false }
        )
    }
}

@Composable
private fun SaveSetupDialog(onSave: (String) -> Unit, onDismiss: () -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Save this setup") },
        text = {
            OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Name") }, singleLine = true)
        },
        confirmButton = { TextButton(onClick = { onSave(name) }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
