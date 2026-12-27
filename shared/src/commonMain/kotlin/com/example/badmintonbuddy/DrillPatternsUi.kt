package com.example.badmintonbuddy

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

const val IMPORT_DRILL_DESTINATION = "Import drill"
private const val PATTERN_NEW = "Pattern builder:new"
const val PATTERN_BUILDER_PREFIX = "Pattern builder:"
const val SHARE_DRILL_PREFIX = "Share drill:"

/** What the pattern builder opens with. */
internal data class PatternBuilderTarget(val patternId: String?, val asCopy: Boolean) {
    val destination: String get() = when {
        patternId == null -> PATTERN_NEW
        asCopy -> "${PATTERN_BUILDER_PREFIX}copy:$patternId"
        else -> "${PATTERN_BUILDER_PREFIX}edit:$patternId"
    }

    companion object {
        fun from(destination: String): PatternBuilderTarget {
            val rest = destination.removePrefix(PATTERN_BUILDER_PREFIX)
            return when {
                rest.startsWith("copy:") -> PatternBuilderTarget(rest.removePrefix("copy:"), asCopy = true)
                rest.startsWith("edit:") -> PatternBuilderTarget(rest.removePrefix("edit:"), asCopy = false)
                else -> PatternBuilderTarget(null, asCopy = false)
            }
        }
    }
}

/** Opens the pattern and sharing screens from Footwork; each takes a destination name. */
internal fun shareDestination(drill: SharedDrill): String = SHARE_DRILL_PREFIX + DrillShareCode.encode(drill)

internal fun DrillPattern.toShared() = SharedDrill.Pattern(name, description, steps)

/** At the top of Footwork setup while a pattern is selected. */
@Composable
internal fun SelectedPatternCard(pattern: DrillPattern, onClear: () -> Unit) {
    val naming = cornerNaming()
    OutlinedCard(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Pattern: ${pattern.name}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(patternStepsText(pattern.steps, naming), style = MaterialTheme.typography.bodyMedium)
            Text(
                "Plays in this order and loops, with the pace, sets and rests below. Corner choices and fake cues are for random drills only.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            OutlinedButton(onClick = onClear) { Text("Back to random corners") }
        }
    }
}

/** Built-in and own patterns; each row opens to show its steps and actions. */
@Composable
internal fun DrillPatternsCard(
    own: List<DrillPattern>,
    selectedId: String?,
    onUse: (DrillPattern) -> Unit,
    onDelete: (DrillPattern) -> Unit,
    onOpen: (destination: String) -> Unit
) {
    var expandedId by rememberSaveable { mutableStateOf<String?>(null) }
    var deletingId by rememberSaveable { mutableStateOf<String?>(null) }

    @Composable
    fun rows(patterns: List<DrillPattern>) = patterns.forEach { pattern ->
        PatternRow(
            pattern = pattern,
            expanded = expandedId == pattern.id,
            selected = selectedId == pattern.id,
            onToggle = { expandedId = if (expandedId == pattern.id) null else pattern.id },
            onUse = { onUse(pattern) },
            onDelete = { deletingId = pattern.id },
            onOpen = onOpen
        )
        if (pattern != patterns.last()) HorizontalDivider()
    }

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Drill patterns", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text(
                "Set sequences instead of random corners.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { onOpen(PATTERN_NEW) }) { Text("Create pattern") }
                OutlinedButton(onClick = { onOpen(IMPORT_DRILL_DESTINATION) }) { Text("Import drill") }
            }
            if (own.isNotEmpty()) {
                Text("Your patterns", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                rows(own)
                Text("Built in", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
            }
            rows(BuiltInPatterns.ALL)
        }
    }

    own.firstOrNull { it.id == deletingId }?.let { pattern ->
        AlertDialog(
            onDismissRequest = { deletingId = null },
            title = { Text("Delete “${pattern.name}”?") },
            text = { Text("This can't be undone.") },
            confirmButton = { TextButton(onClick = { deletingId = null; onDelete(pattern) }) { Text("Delete") } },
            dismissButton = { TextButton(onClick = { deletingId = null }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun PatternRow(
    pattern: DrillPattern,
    expanded: Boolean,
    selected: Boolean,
    onToggle: () -> Unit,
    onUse: () -> Unit,
    onDelete: () -> Unit,
    onOpen: (String) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                .clickable(role = Role.Button, onClickLabel = if (expanded) "hide steps" else "show steps", onClick = onToggle)
                .semantics { stateDescription = if (expanded) "Expanded" else "Collapsed" },
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text(pattern.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(
                    (if (pattern.steps.size == 1) "1 step" else "${pattern.steps.size} steps") + if (selected) " • Selected" else "",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Icon(if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore, contentDescription = null)
        }
        if (expanded) {
            if (pattern.description.isNotEmpty()) Text(pattern.description, style = MaterialTheme.typography.bodyMedium)
            Text(patternStepsText(pattern.steps, cornerNaming()), style = MaterialTheme.typography.bodySmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onUse, enabled = !selected) { Text(if (selected) "Selected" else "Use pattern") }
                TextButton(onClick = { onOpen(shareDestination(pattern.toShared())) }) { Text("Share") }
                if (pattern.builtIn) {
                    TextButton(onClick = { onOpen(PatternBuilderTarget(pattern.id, asCopy = true).destination) }) { Text("Copy and edit") }
                } else {
                    TextButton(onClick = { onOpen(PatternBuilderTarget(pattern.id, asCopy = false).destination) }) { Text("Edit") }
                    TextButton(onClick = onDelete) { Text("Delete") }
                }
            }
        }
    }
}
