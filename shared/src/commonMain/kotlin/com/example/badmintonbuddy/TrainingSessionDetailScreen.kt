package com.example.badmintonbuddy

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

private const val NOT_RECORDED = "Not recorded"

/** Everything recorded about one drill, with Share and Delete. */
@Composable
fun TrainingSessionDetailScreen(sessionId: Long, onBack: () -> Unit) {
    // Sentinel distinguishes "still loading" from "session not found".
    val loading = remember { Any() }
    val state by rememberStored(loading, sessionId, whenClosed = null) { observeSessionDetail(sessionId) }
    var confirmDelete by rememberSaveable { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            ScreenHeader("Session details", onBack)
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
                item { FactsCard("Drill", drillRows(detail, cornerNaming())) }
                item { FactsCard("Movement", movementRows(detail)) }
                item {
                    FactsCard(REACTIONS_TITLE, detail.reactions?.let(::reactionFacts) ?: listOf("Reaction time" to "Not measured"))
                }
                if (detail.directionFigures.isNotEmpty()) {
                    item { DirectionCard(detail.directionFigures, detail.reactions) }
                }
                if (!detail.hasDetails) {
                    item {
                        MutedText(
                            "This session was saved before detailed tracking was added, so only the summary is available.",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }
        }
    }

    if (confirmDelete) {
        DeleteHistoryDialog(
            "This removes the drill from your history, totals and progress. This can't be undone.",
            delete = { deleteDrill(sessionId) },
            onClose = { deleted ->
                confirmDelete = false
                if (deleted) onBack()
            }
        )
    }
}

/** Asks before [delete] takes something out of the history. [onClose] gets whether it did. */
@Composable
internal fun DeleteHistoryDialog(text: String, delete: suspend DrillHistoryRepository.() -> Unit, onClose: (deleted: Boolean) -> Unit) {
    val scope = rememberCoroutineScope()
    var failed by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = { onClose(false) },
        title = { Text("Delete session?") },
        text = { Text(if (failed) "Couldn't delete the session. Try again." else text) },
        confirmButton = {
            TextButton(onClick = {
                scope.launch {
                    failed = runCatching { DatabaseProvider.repository?.delete() }.isFailure
                    if (!failed) onClose(true)
                }
            }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
        },
        dismissButton = { TextButton(onClick = { onClose(false) }) { Text("Cancel") } }
    )
}

@Composable
private fun SummaryCard(detail: TrainingSessionDetail) = HistorySummaryCard(
    detail.completedAtMillis,
    RecentActivity.drillTitle(detail),
    detail.averageSpeedMs?.let { avg -> "Average speed ${formatSpeed(avg)} • Top ${formatSpeed(detail.topSpeedMs ?: avg)} (est.)" }
)

/** When it was, what it was, and one line about it. */
@Composable
internal fun HistorySummaryCard(finishedAtMillis: Long, title: String, detail: String?) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(formatDateTime(finishedAtMillis), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            detail?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
        }
    }
}

private fun drillRows(d: TrainingSessionDetail, naming: CornerNaming): List<Pair<String, String>> = listOf(
    "Mode" to d.goalMode,
    "Goal" to (d.goalDescription?.let { if (d.endedEarly) "$it, ended early" else it } ?: NOT_RECORDED),
    "Sets" to "${d.totalSets}",
    "Reps" to "${d.totalReps}",
    "Active time" to (d.activeSeconds?.let(SessionMetrics::formatDuration) ?: NOT_RECORDED),
    "Time between calls" to "${formatIntervalSeconds(d.paceSeconds.toDouble())} s",
    "Corners" to when (d.directions.size) {
        0 -> "${d.zonesCount}"
        CourtDirection.entries.size -> "All ${d.directions.size}"
        else -> d.directions.joinToString { naming.name(it) }
    },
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
