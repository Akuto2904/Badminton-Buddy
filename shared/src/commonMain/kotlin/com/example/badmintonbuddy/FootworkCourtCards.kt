package com.example.badmintonbuddy

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

// The court is how the app shows corners: tapped to choose them, or numbered to show a pattern's order.

/** One side of the net seen from above, net at the top, with [zone] drawn in each of its six areas. */
@Composable
internal fun CourtGrid(modifier: Modifier = Modifier, zone: @Composable (CourtDirection, Modifier) -> Unit) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val net = MaterialTheme.colorScheme.primary
            HorizontalDivider(Modifier.weight(1f), thickness = 2.dp, color = net)
            Text("NET", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = net)
            HorizontalDivider(Modifier.weight(1f), thickness = 2.dp, color = net)
        }
        // Front, middle, then back row.
        CourtDirection.entries.chunked(2).forEach { row ->
            Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                row.forEach { zone(it, Modifier.weight(1f).fillMaxHeight()) }
            }
        }
    }
}

/** Sets of corners players ask for by name, in the order "Quick picks" lists them. */
internal fun cornerPicks(naming: CornerNaming): List<Pair<String, Set<CourtDirection>>> {
    fun side(corner: CourtDirection) = naming.name(corner).substringAfter('-')
    return listOf(
        "All 6" to CourtDirection.ALL,
        "4 corners" to CourtDirection.FOUR_CORNERS,
        "Front only" to CourtDirection.FRONT_ONLY,
        "Middle only" to CourtDirection.MIDDLE_ONLY,
        "Back only" to CourtDirection.BACK_ONLY,
        "${side(CourtDirection.FRONT_LEFT)} side only" to CourtDirection.LEFT_SIDE,
        "${side(CourtDirection.FRONT_RIGHT)} side only" to CourtDirection.RIGHT_SIDE
    )
}

/** What is chosen, in words: "4 corners", "3 of 6". Tells a first-time player what to do. */
internal fun cornerSummary(selected: Set<CourtDirection>, naming: CornerNaming): String = when {
    selected.isEmpty() -> "Tap at least one corner"
    selected.size == CourtDirection.entries.size -> "All 6. Tap one to leave it out."
    else -> cornerPicks(naming).firstOrNull { it.second == selected }?.first ?: "${selected.size} of ${CourtDirection.entries.size}"
}

/** Choose the corners of a random drill by tapping the court. "Quick picks" sets several at once. */
@Composable
internal fun CornerPickerCard(
    selected: Set<CourtDirection>,
    focus: CourtDirection?,
    onToggle: (CourtDirection) -> Unit,
    onPick: (Set<CourtDirection>) -> Unit,
    onClearFocus: () -> Unit
) {
    val cues by SettingsRepository.drillCues.collectAsState()
    val naming = cues.naming
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            CardHeader(
                title = "Corners",
                detail = cornerSummary(selected, naming),
                detailColor = if (selected.isEmpty()) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
            ) { QuickPicks(selected, naming, onPick) }
            CourtGrid { corner, modifier ->
                CornerToggle(
                    name = naming.name(corner),
                    // With number calls, the number to listen for.
                    number = if (cues.cueStyle == CueStyle.NUMBERS) CuePhrases.number(corner) else null,
                    selected = corner in selected,
                    focused = corner == focus,
                    onToggle = { onToggle(corner) },
                    modifier = modifier
                )
            }
            if (focus != null) {
                // Set by "Train this corner" on Progress; changing the corners clears it.
                Row(verticalAlignment = Alignment.CenterVertically) {
                    MutedText("${naming.name(focus)} gets about 40% of the calls.", Modifier.weight(1f))
                    TextButton(onClick = onClearFocus) { Text("Clear focus") }
                }
            }
        }
    }
}

@Composable
private fun QuickPicks(selected: Set<CourtDirection>, naming: CornerNaming, onPick: (Set<CourtDirection>) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        TextButton(onClick = { open = true }) {
            Text("Quick picks")
            Icon(Icons.Default.ArrowDropDown, contentDescription = null)
        }
        AppMenu(expanded = open, onDismiss = { open = false }) {
            cornerPicks(naming).forEach { (label, corners) ->
                PickMenuItem(label, selected = corners == selected) {
                    open = false
                    onPick(corners)
                }
            }
        }
    }
}

/** One area of the court as a tick box: filled with a tick when it is in the drill, plain when it isn't. */
@Composable
private fun CornerToggle(
    name: String,
    number: Int?,
    selected: Boolean,
    focused: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        checked = selected,
        onCheckedChange = { onToggle() },
        modifier = modifier.semantics { role = Role.Checkbox },
        shape = RoundedCornerShape(10.dp),
        color = if (selected) colors.primaryContainer else colors.surface,
        contentColor = if (selected) colors.onPrimaryContainer else colors.onSurfaceVariant,
        border = BorderStroke(if (selected) 2.dp else 1.dp, if (selected) colors.primary else colors.outlineVariant)
    ) {
        Row(
            Modifier.heightIn(min = 56.dp).padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                when {
                    !selected -> Icons.Default.RadioButtonUnchecked
                    focused -> Icons.Default.Star
                    else -> Icons.Default.CheckCircle
                },
                contentDescription = if (focused) "Focus corner" else null,
                modifier = Modifier.size(20.dp),
                tint = if (selected) colors.primary else colors.outline
            )
            Text(
                wrappable(name),
                Modifier.weight(1f),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
            )
            number?.let { Text("$it", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold) }
        }
    }
}

/** The chosen pattern, drawn on the same court with each step's number where it is played. */
@Composable
internal fun PatternCard(pattern: DrillPattern, onChange: () -> Unit) {
    val naming = cornerNaming()
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            CardHeader(pattern.name, pattern.description.ifEmpty { null }) {
                TextButton(onClick = onChange) { Text("Change") }
            }
            // TalkBack reads the steps in order from the text below instead.
            CourtGrid(Modifier.clearAndSetSemantics { }) { corner, modifier ->
                PatternZone(naming.name(corner), patternOrder(pattern.steps, corner), modifier)
            }
            MutedText("${patternStepsText(pattern.steps, naming)}. Then it starts again.", style = MaterialTheme.typography.bodySmall)
        }
    }
}

/** "1, 3": when [corner] comes up in [steps]; empty if it never does. */
internal fun patternOrder(steps: List<PatternStep>, corner: CourtDirection): String =
    steps.indices.filter { steps[it].corner == corner }.joinToString(", ") { "${it + 1}" }

@Composable
private fun PatternZone(name: String, order: String, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    val used = order.isNotEmpty()
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(10.dp),
        color = if (used) colors.primaryContainer else colors.surface,
        contentColor = if (used) colors.onPrimaryContainer else colors.onSurfaceVariant,
        border = BorderStroke(1.dp, if (used) colors.primary else colors.outlineVariant)
    ) {
        Column(Modifier.heightIn(min = 56.dp).padding(horizontal = 12.dp, vertical = 6.dp), verticalArrangement = Arrangement.Center) {
            if (used) Text(order, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 2)
            Text(wrappable(name), style = MaterialTheme.typography.bodySmall)
        }
    }
}

/** Lets a corner's name wrap after its hyphen: with large text "Front-Right" would otherwise split mid-word. */
private fun wrappable(name: String) = name.replace("-", "-\u200B")
