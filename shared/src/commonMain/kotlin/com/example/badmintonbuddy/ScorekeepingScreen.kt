package com.example.badmintonbuddy

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedIconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel

@Composable
fun ScorekeepingScreen(
    onBack: () -> Unit,
    onOpenHistory: () -> Unit,
    viewModel: ScorekeepingViewModel = viewModel(key = "scorekeeping") { ScorekeepingViewModel() }
) {
    val score = viewModel.score
    val config = score.config
    val names = viewModel.names
    val type = config.matchType
    var showCourt by rememberSaveable { mutableStateOf(true) }
    var editingNames by rememberSaveable { mutableStateOf(false) }
    val micPermission = rememberMicPermission()
    val voice = rememberVoiceScoringController(viewModel, micPermission)
    // Released as soon as the switch goes off or the screen leaves composition.
    if (voice.enabled) KeepScreenOn()

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                AppBackButton(onClick = onBack)
                Text("Start Match", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            }
        }

        // Optional setup: defaults (singles, default names) let scoring start immediately.
        item {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                MatchType.entries.forEach { option ->
                    FilterChip(
                        selected = type == option,
                        onClick = { viewModel.setMatchType(option) },
                        label = { Text(option.label) }
                    )
                }
                TextButton(onClick = { editingNames = true }) { Text("Edit names") }
                TextButton(onClick = onOpenHistory) { Text("Match history") }
            }
        }

        item {
            Text(
                statusLine(score, names),
                modifier = Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = if (score.finished) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onBackground,
                textAlign = TextAlign.Center
            )
        }

        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Side.entries.forEach { side ->
                    ScorePanel(
                        side = side,
                        label = names.team(side, type),
                        score = score,
                        onAdd = { viewModel.addPoint(side) },
                        onRemove = { viewModel.removePoint(side) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        item {
            VoiceScoringSection(scoreboard = viewModel, controller = voice, permission = micPermission)
        }

        item {
            Row(
                modifier = Modifier.switchRow(value = showCourt, onValueChange = { showCourt = it }),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Show court positions", modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                Switch(checked = showCourt, onCheckedChange = null)
            }
        }
        if (showCourt && !score.finished) {
            item {
                CourtPositionsDiagram(score = score, names = names)
            }
            if (type == MatchType.DOUBLES) {
                item {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Side.entries.forEach { side ->
                            TextButton(onClick = { viewModel.swapPositions(side) }) {
                                Text("Swap ${names.short(side, type)} sides")
                            }
                        }
                    }
                }
            }
        }

        if (score.finishedSets.isNotEmpty()) {
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Completed sets", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        score.finishedSets.forEachIndexed { index, set ->
                            Text(
                                "Set ${index + 1}: ${names.short(Side.A, type)} ${set.pointsA} – ${set.pointsB} " +
                                    "${names.short(Side.B, type)}  (${names.short(set.winner, type)} won)",
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                    }
                }
            }
        }

        item {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (score.finished) {
                    Button(onClick = viewModel::continueMatch) { Text("Continue match / Add set") }
                }
                OutlinedButton(onClick = viewModel::undo, enabled = viewModel.canUndo) { Text("Undo") }
                OutlinedButton(onClick = viewModel::switchServer, enabled = !score.finished) { Text("Switch server") }
                OutlinedButton(onClick = viewModel::resetSet, enabled = !score.finished) { Text("Reset set") }
                if (score.finished) {
                    OutlinedButton(onClick = viewModel::newMatch) { Text("New match") }
                } else {
                    Button(onClick = viewModel::newMatch) { Text("New match") }
                }
            }
        }
        if (viewModel.currentRecordId != null) {
            item {
                Text(
                    "✓ Saved to match history after each set",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Match settings", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Text(
                        "Changing sets or points starts a new match.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(1, 3).forEach { sets ->
                            FilterChip(
                                selected = config.bestOf == sets,
                                onClick = { viewModel.setBestOf(sets) },
                                label = { Text("Best of $sets") }
                            )
                        }
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ScoreConfig.PRESET_TARGETS.forEach { points ->
                            FilterChip(
                                selected = config.targetPoints == points,
                                onClick = { viewModel.setTargetPoints(points) },
                                label = { Text("$points points") }
                            )
                        }
                    }
                    CustomTargetStepper(target = config.targetPoints, onTargetChange = viewModel::setTargetPoints)
                    HorizontalDivider()
                    Row(
                        modifier = Modifier.switchRow(value = config.winByTwo, onValueChange = viewModel::setWinByTwo),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("Win by 2 points", style = MaterialTheme.typography.bodyLarge)
                            Text(
                                if (config.winByTwo) "Set ends at ${config.pointCap} at the latest (BWF ${if (config.targetPoints == 21) "rule" else "style"})"
                                else "First to ${config.targetPoints} wins the set",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(checked = config.winByTwo, onCheckedChange = null)
                    }
                }
            }
        }
    }

    if (editingNames) {
        NamesDialog(
            names = names,
            type = type,
            onNameChange = viewModel::setName,
            onDismiss = { editingNames = false }
        )
    }
}

private fun statusLine(score: MatchScore, names: PlayerNames): String {
    val type = score.config.matchType
    if (score.finished) {
        val winner = score.winner
            ?: return "Series level at ${score.setsA}–${score.setsB} sets"
        return "${names.team(winner, type)} wins the match ${score.sets(winner)}–${score.sets(winner.other)}!"
    }
    val extraSetNote = score.setLimit?.let { " • Extra set ${score.currentSetNumber} of $it" }.orEmpty()
    val service = score.service
    val server = names.player(service.servingSide, service.serverIndex, type)
    val receiver = names.player(service.receivingSide, service.receiverIndex, type)
    return "Set ${score.currentSetNumber} • Sets ${score.setsA}–${score.setsB}$extraSetNote\n" +
        "$server serves from the ${service.box.label.lowercase()} to $receiver"
}

@Composable
private fun ScorePanel(
    side: Side,
    label: String,
    score: MatchScore,
    onAdd: () -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier
) {
    val serving = !score.finished && score.server == side
    val points = score.points(side)
    val finished = score.finished
    Card(
        onClick = onAdd,
        enabled = !finished,
        modifier = modifier.semantics(mergeDescendants = true) {
            contentDescription = "$label: $points points, ${score.sets(side)} sets" +
                (if (serving) ", serving" else "") + ". Tap to add a point."
        },
        colors = CardDefaults.cardColors(
            containerColor = if (serving) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
            disabledContainerColor = MaterialTheme.colorScheme.surfaceVariant
        ),
        border = if (score.winner == side) BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else null
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(label, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
            Text(
                if (serving) "● SERVING" else " ",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Bold
            )
            Text("$points", style = MaterialTheme.typography.displayLarge, fontWeight = FontWeight.ExtraBold)
            Text("Sets: ${score.sets(side)}", style = MaterialTheme.typography.titleMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedIconButton(onClick = onRemove, enabled = !finished && points > 0) {
                    Icon(Icons.Default.Remove, contentDescription = "Remove point from $label")
                }
                Button(onClick = onAdd, enabled = !finished, modifier = Modifier.height(48.dp)) {
                    Icon(Icons.Default.Add, contentDescription = "Add point to $label")
                }
            }
        }
    }
}

/**
 * Mini court, Team B at the top (facing down) and Team A at the bottom (facing up). Each team's
 * right court is on its own right, so A-right is bottom-right and B-right is top-left: diagonal.
 */
@Composable
private fun CourtPositionsDiagram(score: MatchScore, names: PlayerNames) {
    val type = score.config.matchType
    val service = score.service

    @Composable
    fun box(side: Side, box: CourtBox, modifier: Modifier) {
        val isServer = side == service.servingSide && box == service.box
        val isReceiver = side == service.receivingSide && box == service.box
        val playerIndex = if (type == MatchType.SINGLES) 0 else score.playerIn(side, box)
        // Singles: only the two active courts are occupied.
        val occupant = if (type == MatchType.DOUBLES || isServer || isReceiver) names.player(side, playerIndex, type) else null
        val colors = MaterialTheme.colorScheme
        val container = when {
            isServer -> colors.primary
            isReceiver -> colors.primaryContainer
            else -> colors.surfaceVariant
        }
        val content = when {
            isServer -> colors.onPrimary
            isReceiver -> colors.onPrimaryContainer
            else -> colors.onSurfaceVariant
        }
        val role = when {
            isServer -> "SERVER"
            isReceiver -> "RECEIVER"
            else -> null
        }
        Box(
            modifier = modifier
                .heightIn(min = 64.dp)
                .background(container)
                .border(1.dp, colors.outline)
                .padding(6.dp)
                .semantics(mergeDescendants = true) {
                    contentDescription = "${names.short(side, type)} ${box.label.lowercase()} service court: " +
                        (occupant ?: "empty") + (role?.let { ", ${it.lowercase()}" } ?: "")
                },
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    "${box.label} court",
                    style = MaterialTheme.typography.labelSmall,
                    color = content
                )
                if (occupant != null) {
                    Text(
                        occupant,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = content,
                        textAlign = TextAlign.Center
                    )
                }
                if (role != null) {
                    Text(role, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.ExtraBold, color = content)
                }
            }
        }
    }

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(names.team(Side.B, type), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
            Column(Modifier.fillMaxWidth().border(2.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(4.dp))) {
                // Team B faces down the screen: its right court is on the screen's left.
                Row(Modifier.fillMaxWidth()) {
                    box(Side.B, CourtBox.RIGHT, Modifier.weight(1f))
                    box(Side.B, CourtBox.LEFT, Modifier.weight(1f))
                }
                Box(
                    Modifier.fillMaxWidth().height(4.dp).background(MaterialTheme.colorScheme.onSurface)
                        .semantics { contentDescription = "Net" }
                )
                Row(Modifier.fillMaxWidth()) {
                    box(Side.A, CourtBox.LEFT, Modifier.weight(1f))
                    box(Side.A, CourtBox.RIGHT, Modifier.weight(1f))
                }
            }
            Text(names.team(Side.A, type), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
            Text(
                if (type == MatchType.SINGLES) "Even score: serve from the right. Odd: from the left."
                else "Serving side wins: server switches courts. Receiving side wins: no one moves and they serve.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun NamesDialog(
    names: PlayerNames,
    type: MatchType,
    onNameChange: (Int, String) -> Unit,
    onDismiss: () -> Unit
) {
    // Singles uses one name per side (indexes 0 and 2); doubles uses all four.
    val fields = if (type == MatchType.SINGLES) listOf(0 to Side.A, 2 to Side.B)
    else listOf(0 to Side.A, 1 to Side.A, 2 to Side.B, 3 to Side.B)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Player names") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    "Optional. Leave blank to use the default.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                fields.forEach { (index, side) ->
                    val placeholder = PlayerNames().player(side, index % 2, type)
                    OutlinedTextField(
                        value = names.entries[index],
                        onValueChange = { onNameChange(index, it) },
                        label = { Text(if (type == MatchType.SINGLES) "Side ${side.name}" else "Team ${side.name} player") },
                        placeholder = { Text(placeholder) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } }
    )
}

/** Custom points-per-set: a numeric field plus −/+ steppers, always clamped to 1–99. */
@Composable
private fun CustomTargetStepper(target: Int, onTargetChange: (Int) -> Unit) {
    var text by remember(target) { mutableStateOf(target.toString()) }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Custom", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        OutlinedIconButton(
            onClick = { onTargetChange(ScoreConfig.clampTarget(target - 1)) },
            enabled = target > ScoreConfig.MIN_TARGET
        ) { Icon(Icons.Default.Remove, contentDescription = "Fewer points per set") }
        OutlinedTextField(
            value = text,
            onValueChange = { input ->
                val digits = input.filter(Char::isDigit).take(2)
                text = digits
                if (digits.isNotEmpty()) onTargetChange(ScoreConfig.parseTarget(digits, target))
            },
            modifier = Modifier.width(88.dp),
            singleLine = true,
            textStyle = MaterialTheme.typography.titleMedium.copy(textAlign = TextAlign.Center),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            supportingText = { Text("1–99") },
            label = { Text("Points") }
        )
        OutlinedIconButton(
            onClick = { onTargetChange(ScoreConfig.clampTarget(target + 1)) },
            enabled = target < ScoreConfig.MAX_TARGET
        ) { Icon(Icons.Default.Add, contentDescription = "More points per set") }
    }
}
