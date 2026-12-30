package com.example.badmintonbuddy

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.badmintonbuddy.db.SavedDrillPreset

/**
 * Plain-language preset summary, e.g. "20 reps × 2 sets • 1.5 s between changes • 4 corners: Front-Left, …".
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
    return "$goal • ${formatIntervalSeconds(intervalSeconds)} s between changes • $corners"
}

/** The player's saved setups: load, share or remove one, or save the current setup. */
@Composable
internal fun SavedDrillPresetsCard(
    presets: List<SavedDrillPreset>,
    isDrillActive: Boolean,
    onSaveClick: () -> Unit,
    onLoadPreset: (SavedDrillPreset) -> Unit,
    onDeletePreset: (Long) -> Unit,
    onSharePreset: (SavedDrillPreset) -> Unit,
    patternSelected: Boolean
) {
    val naming = cornerNaming()
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Title and button on separate lines, so neither gets squeezed at large text sizes.
            Text("Saved drill presets", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            OutlinedButton(onClick = onSaveClick, enabled = !isDrillActive) {
                Text("Save current setup as a preset")
            }
            if (patternSelected) {
                MutedText(
                    "A preset saves the pace, goal, sets and corners, not the selected pattern. Loading one goes back to random corners.",
                    style = MaterialTheme.typography.bodySmall
                )
            }
            if (presets.isEmpty()) {
                MutedText(
                    "Save your setup to load it again later."
                )
            } else {
                presets.forEach { preset ->
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(preset.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        MutedText(
                            drillPresetSummary(
                                preset.goalMode, preset.targetReps, preset.targetDurationSeconds,
                                preset.totalSets, preset.intervalSeconds, preset.directionsCsv, naming
                            ),
                            style = MaterialTheme.typography.bodySmall
                        )
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = { onLoadPreset(preset) },
                                enabled = !isDrillActive
                            ) { Text("Load setup") }
                            TextButton(onClick = { onSharePreset(preset) }) { Text("Share") }
                            TextButton(onClick = { onDeletePreset(preset.id) }) { Text("Remove") }
                        }
                    }
                    if (preset != presets.last()) HorizontalDivider()
                }
            }
        }
    }
}
