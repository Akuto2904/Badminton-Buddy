package com.example.badmintonbuddy

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

/** A training plan session in the history: the session as a whole, then each of its drills. */
@Composable
internal fun PlanWorkoutScreen(logId: Long, onBack: () -> Unit, onOpenDrill: (Long) -> Unit) {
    // Tells "still loading" from "not found".
    val loading = remember { Any() }
    val state by rememberStored(loading, logId, whenClosed = null) { observePlanWorkout(logId) }
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    val workout = state as? PlanWorkout

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item { ScreenHeader("Session details", onBack) }
        if (state === loading) return@LazyColumn
        if (workout == null) {
            item { Text("This session is no longer in your history.", style = MaterialTheme.typography.bodyLarge) }
            return@LazyColumn
        }
        item { HistorySummaryCard(workout.played.log.finishedAtMillis, workout.played.title, workout.played.place) }
        item {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SharePlanWorkoutButton(workout) { onClick -> OutlinedButton(onClick) { Text("Share") } }
                OutlinedButton(onClick = { confirmDelete = true }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
            }
        }
        item { FactsCard("Session", planWorkoutFacts(workout)) }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionLabel("DRILLS", Modifier.semantics { heading() })
                RowsCard(workout.drills) { drill ->
                    LinkRow(
                        workout.titleOf(drill),
                        detail = "${RecentActivity.drillTitle(drill)} • ${RecentActivity.drillDetail(drill)}"
                    ) { onOpenDrill(drill.id) }
                }
            }
        }
    }

    if (confirmDelete && workout != null) {
        DeleteHistoryDialog(
            "This removes its ${counted(workout.drills.size, "drill")} from your history, totals and progress. " +
                "Your place in the plan stays the same. This can't be undone.",
            delete = { deleteDrills(workout.drills.map { it.id }) },
            onClose = { deleted ->
                confirmDelete = false
                if (deleted) onBack()
            }
        )
    }
}

/** The figures of a plan session, label to value. Leaves out what wasn't measured or answered. */
internal fun planWorkoutFacts(workout: PlanWorkout): List<Pair<String, String>> {
    val log = workout.played.log
    return listOfNotNull(
        "Result" to if (log.completed) "Completed" else "Ended early",
        log.keepUp?.let { "Against your usual speed" to it.text },
        log.feel?.let { "How it felt" to it.label },
        "Time between calls" to paceText(log.paceTenths),
        "Reps" to "${workout.reps}",
        "Active time" to SessionMetrics.formatDuration(workout.activeSeconds),
        workout.averageSpeedMs?.let { "Average speed (est.)" to formatSpeed(it) },
        workout.topSpeedMs?.let { "Top speed (est.)" to formatSpeed(it) }
    )
}
