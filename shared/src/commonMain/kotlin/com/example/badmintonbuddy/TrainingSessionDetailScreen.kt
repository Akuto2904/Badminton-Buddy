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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch

private const val NOT_RECORDED = "Not recorded"

@Composable
fun TrainingSessionDetailScreen(sessionId: Long, onBack: () -> Unit) {
    val repository = DatabaseProvider.repository
    // Sentinel distinguishes "still loading" from "session not found".
    val loading = remember { Any() }
    val state by remember(repository, sessionId) {
        repository?.observeSessionDetail(sessionId) ?: flowOf(null)
    }.collectAsState(initial = loading)
    val scope = rememberCoroutineScope()
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    var deleteFailed by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                AppBackButton(onClick = onBack)
                Text("Session details", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            }
        }
        val detail = state as? TrainingSessionDetail
        when {
            state === loading -> Unit
            detail == null -> item {
                Text("This session is no longer in your history.", style = MaterialTheme.typography.bodyLarge)
            }
            else -> {
                item { SummaryCard(detail) }
                item {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        ShareDrillButton(detail)
                        OutlinedButton(onClick = { confirmDelete = true }) {
                            Text("Delete", color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
                item { SessionSection("Drill", drillRows(detail)) }
                item { SessionSection("Movement", movementRows(detail)) }
                item {
                    SessionSection("Reactions (est.)", reactionRows(detail))
                }
                if (detail.directionFigures.isNotEmpty() || detail.reactions?.perCorner?.isNotEmpty() == true) {
                    item { DirectionTable(detail) }
                }
                if (!detail.hasDetails) {
                    item {
                        Text(
                            "This session was saved before detailed tracking was added, so only the summary is available.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete session?") },
            text = {
                Text(
                    if (deleteFailed) "Couldn't delete the session. Try again."
                    else "This removes the drill from your history, totals and progress. This can't be undone."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch {
                        deleteFailed = runCatching { repository?.deleteDrill(sessionId) }.isFailure
                        if (!deleteFailed) {
                            confirmDelete = false
                            onBack()
                        }
                    }
                }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false; deleteFailed = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun SummaryCard(detail: TrainingSessionDetail) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                PracticeClipStore.formatDate(detail.completedAtMillis),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold
            )
            Text(
                "${detail.goalMode} • ${detail.totalSets} set(s) • ${detail.totalReps} reps",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            detail.averageSpeedMs?.let { avg ->
                Text(
                    "Average speed ${formatSpeed(avg)} • Top ${formatSpeed(detail.topSpeedMs ?: avg)} (est.)",
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        }
    }
}

private fun drillRows(d: TrainingSessionDetail): List<Pair<String, String>> = listOf(
    "Mode" to d.goalMode,
    "Goal" to (d.goalDescription ?: NOT_RECORDED),
    "Sets completed" to "${d.totalSets}",
    "Reps completed" to "${d.totalReps}",
    "Active time" to (d.activeSeconds?.let(SessionMetrics::formatDuration) ?: NOT_RECORDED),
    "Cue interval" to "${formatIntervalSeconds(d.paceSeconds.toDouble())} s",
    "Zones" to if (d.directions.isNotEmpty()) d.directions.joinToString { it.shortLabel } + " (${d.zonesCount})" else "${d.zonesCount}",
    "Fake cues" to when (d.fakeCuesEnabled) {
        null -> NOT_RECORDED
        true -> "On"
        false -> "Off"
    }
)

private fun movementRows(d: TrainingSessionDetail): List<Pair<String, String>> = when {
    !d.hasDetails -> listOf("Motion sensor" to NOT_RECORDED)
    d.sensorActive != true -> listOf("Motion sensor" to "Not available for this session")
    else -> listOf(
        "Movements detected" to "${d.movementPulses ?: 0}",
        "Movement rate" to SessionMetrics.formatRate(d.movesPerMinute),
        "Measured moves" to "${d.measuredMoves}",
        "Average speed (est.)" to (d.averageSpeedMs?.let(::formatSpeed) ?: "No movement measured"),
        "Top speed (est.)" to (d.topSpeedMs?.let(::formatSpeed) ?: "No movement measured")
    )
}

private fun reactionRows(d: TrainingSessionDetail): List<Pair<String, String>> {
    val r = d.reactions ?: return listOf("Reaction time" to "Not measured")
    return listOfNotNull(
        "Reaction time (median)" to (r.medianMs?.let(::formatReaction) ?: "No reaction measured"),
        r.bestMs?.let { "Best reaction" to formatReaction(it) },
        "Measured reactions" to "${r.valid}",
        "Started too early" to "${r.anticipated}",
        "Missed" to "${r.missed}",
        if (r.fakesShown > 0) "Fooled by fake cues" to "${r.fakesFooled} of ${r.fakesShown}" else null
    )
}

@Composable
private fun SessionSection(title: String, rows: List<Pair<String, String>>) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                title,
                modifier = Modifier.semantics { heading() },
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            rows.forEachIndexed { index, (label, value) ->
                if (index > 0) HorizontalDivider()
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        label,
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        value,
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        textAlign = TextAlign.End
                    )
                }
            }
        }
    }
}

@Composable
private fun DirectionTable(detail: TrainingSessionDetail) {
    val naming = cornerNaming()
    SessionSection(
        "By direction (est.)",
        CourtDirection.entries.mapNotNull { direction ->
            val speed = detail.directionFigures.firstOrNull { it.direction == direction }
                ?.let { "${it.moves} moves • avg ${formatSpeed(it.averageMs)} • top ${formatSpeed(it.topMs)}" }
            val reaction = detail.reactions?.medianFor(direction)?.let { "reaction ${formatReaction(it)}" }
            listOfNotNull(speed, reaction).takeIf { it.isNotEmpty() }?.let { naming.name(direction) to it.joinToString(" • ") }
        }
    )
}
