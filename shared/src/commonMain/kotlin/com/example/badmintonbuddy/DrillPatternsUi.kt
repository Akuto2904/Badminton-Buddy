package com.example.badmintonbuddy

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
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

/** Built-in and own patterns: tap one to use it, with sharing and editing behind "⋮". */
@Composable
internal fun PatternsSheet(
    own: List<DrillPattern>,
    selectedId: String?,
    onUse: (DrillPattern) -> Unit,
    onDelete: (DrillPattern) -> Unit,
    onOpen: (destination: String) -> Unit,
    onDismiss: () -> Unit
) {
    var deletingId by rememberSaveable { mutableStateOf<String?>(null) }

    @Composable
    fun rows(patterns: List<DrillPattern>) = RowsCard(patterns) { pattern ->
        fun open(asCopy: Boolean) = onOpen(PatternBuilderTarget(pattern.id, asCopy).destination)
        PickRow(
            title = pattern.name,
            detail = pattern.description.ifEmpty { patternStepsText(pattern.steps, cornerNaming()) },
            pickLabel = "use this pattern",
            selected = pattern.id == selectedId,
            actions = listOf("Share" to { onOpen(shareDestination(pattern.toShared())) }) +
                if (pattern.builtIn) listOf("Copy and edit" to { open(asCopy = true) })
                else listOf("Edit" to { open(asCopy = false) }, "Delete" to { deletingId = pattern.id }),
            onPick = { onUse(pattern) }
        )
    }

    AppSheet("Patterns", onDismiss) {
        item {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { onOpen(PATTERN_NEW) }) { Text("Create pattern") }
                OutlinedButton(onClick = { onOpen(IMPORT_DRILL_DESTINATION) }) { Text("Import drill") }
            }
        }
        if (own.isNotEmpty()) {
            item { SectionLabel("YOUR PATTERNS") }
            item { rows(own) }
            item { SectionLabel("BUILT IN") }
        }
        item { rows(BuiltInPatterns.ALL) }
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
