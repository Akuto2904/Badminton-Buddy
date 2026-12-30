package com.example.badmintonbuddy

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.badmintonbuddy.db.DrillHistory

/** The all-time totals, then every saved drill, newest first, with a card for each month. */
@Composable
fun TrainingHistoryScreen(onBack: () -> Unit, onOpenSession: (Long) -> Unit) {
    val drills by rememberStored(emptyList()) { observeAllDrills() }
    val totalSessions by rememberStored(0L) { observeTotalSessions() }
    val lifetimeReps by rememberStored(0L) { observeLifetimeReps() }
    val months = remember(drills) {
        drills.groupBy {
            val date = LocalDays.civil(LocalDays.epochDay(it.completedAtMillis, UtcOffsetAt.device))
            LocalDays.monthYear(date.year, date.month)
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        ScreenHeader(TRAINING_HISTORY_DESTINATION, onBack, Modifier.fillMaxWidth().padding(16.dp))
        LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)) {
            item(key = "totals") {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        StatRow(
                            listOf(
                                "$totalSessions" to if (totalSessions == 1L) "Drill" else "Drills",
                                "$lifetimeReps" to if (lifetimeReps == 1L) "Rep" else "Reps"
                            )
                        )
                        if (drills.isEmpty()) MutedText("Finish a drill on the Footwork tab and it will appear here.")
                    }
                }
            }
            months.forEach { (month, entries) ->
                item(key = month) {
                    SectionLabel(month.uppercase(), Modifier.padding(top = 18.dp, bottom = 6.dp).semantics { heading() })
                }
                // Looks like one card, but each drill is its own list item, so only the rows on screen
                // are built however long the history gets.
                itemsIndexed(entries, key = { _, entry -> entry.id }) { index, entry ->
                    CardSlice(first = index == 0, last = index == entries.lastIndex) {
                        if (index > 0) HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)
                        DrillRow(entry, onClick = { onOpenSession(entry.id) })
                    }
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
        ),
        content = content
    )
}

@Composable
private fun DrillRow(entry: DrillHistory, onClick: () -> Unit) {
    val session = remember(entry) { TrainingSessionDetail.from(entry) }
    LinkRow(
        title = RecentActivity.drillTitle(session),
        overline = formatDateTime(entry.completedAtMillis),
        detail = RecentActivity.drillDetail(session),
        onClick = onClick
    )
}
