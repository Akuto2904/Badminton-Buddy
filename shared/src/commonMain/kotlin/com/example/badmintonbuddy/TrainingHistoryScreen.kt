package com.example.badmintonbuddy

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.shape.ZeroCornerSize
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.badmintonbuddy.db.DrillHistory

/** Every saved drill, newest first, under the all-time totals. */
@Composable
fun TrainingHistoryScreen(onBack: () -> Unit, onOpenSession: (Long) -> Unit) {
    val drillHistory by rememberStored(emptyList()) { observeAllDrills() }
    val totalSessions by rememberStored(0L) { observeTotalSessions() }
    val lifetimeReps by rememberStored(0L) { observeLifetimeReps() }

    Column(modifier = Modifier.fillMaxSize()) {
        ScreenHeader(TRAINING_HISTORY_DESTINATION, onBack, Modifier.fillMaxWidth().padding(16.dp))
        // Looks like one card, but each session is its own list item, so only the rows on screen are
        // built however long the history gets.
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)
        ) {
            item(key = "summary") {
                CardSlice(first = true, last = drillHistory.isEmpty()) {
                    HistorySummary(totalSessions, lifetimeReps, isEmpty = drillHistory.isEmpty())
                }
            }
            itemsIndexed(drillHistory, key = { _, entry -> entry.id }) { index, entry ->
                CardSlice(first = false, last = index == drillHistory.lastIndex) {
                    SessionRow(entry, onClick = { onOpenSession(entry.id) })
                }
            }
        }
    }
}

/** One horizontal slice of a tall card: only the [first] and [last] slices have rounded corners. */
@Composable
private fun CardSlice(first: Boolean, last: Boolean, content: @Composable ColumnScope.() -> Unit) {
    val corners = MaterialTheme.shapes.medium
    val square: CornerSize = ZeroCornerSize
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = corners.copy(
            topStart = if (first) corners.topStart else square,
            topEnd = if (first) corners.topEnd else square,
            bottomStart = if (last) corners.bottomStart else square,
            bottomEnd = if (last) corners.bottomEnd else square
        )
    ) {
        Column(
            Modifier.fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, top = if (first) 16.dp else 12.dp, bottom = if (last) 16.dp else 0.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            content = content
        )
    }
}

@Composable
private fun HistorySummary(totalSessions: Long, lifetimeReps: Long, isEmpty: Boolean) {
    Text("Saved Training History", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
        StatColumn("$totalSessions", "Sessions")
        StatColumn("$lifetimeReps", "Total Reps")
    }
    HorizontalDivider()
    MutedText(
        if (isEmpty) "No completed drills yet. Finish a Footwork session to log it here."
        else "Tap a session for its full breakdown.",
        style = MaterialTheme.typography.bodySmall
    )
}

@Composable
private fun SessionRow(entry: DrillHistory, onClick: () -> Unit) {
    val pace = formatIntervalSeconds(entry.paceSeconds)
    val speed = SessionMetrics.measuredSpeed(entry.averageSpeedMs)?.let { " • avg ${formatSpeed(it)}" }.orEmpty()
    OutlinedCard(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Row(modifier = Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    formatDateTime(entry.completedAtMillis),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    "${entry.goalMode} • ${entry.totalSets} Set(s)",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold
                )
                MutedText(
                    "${entry.totalReps} reps @ ${pace}s (${entry.zonesCount} zones)$speed",
                    style = MaterialTheme.typography.bodySmall
                )
            }
            Chevron()
        }
    }
}
