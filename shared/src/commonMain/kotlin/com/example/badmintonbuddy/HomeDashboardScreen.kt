package com.example.badmintonbuddy

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DirectionsRun
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Scoreboard
import androidx.compose.material.icons.filled.SelfImprovement
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SportsTennis
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val RECENT_ROWS = 3

/** The Home tab: start a drill, this week, the rest of the app as tiles, and the latest drills and matches. */
@Composable
fun HomeDashboardScreen(
    playerName: String,
    onOpenFootwork: () -> Unit,
    onQuickStartDrill: () -> Unit,
    onOpenTechnique: () -> Unit,
    onOpenScorekeeping: () -> Unit,
    onOpenMatchHistory: () -> Unit,
    onOpenRules: () -> Unit,
    onOpenEquipment: () -> Unit,
    onOpenWarmUp: () -> Unit,
    onOpenPracticeClips: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenProgress: () -> Unit,
    onOpenTrainingHistory: () -> Unit,
    onOpenSession: (Long) -> Unit,
    onOpenMatch: (Long) -> Unit
) {
    val history by rememberStored(emptyList()) { observeAllDrills() }
    val matches by rememberStored(emptyList()) { this.matches.observeAll() }
    val recentActivity = remember(history, matches) { RecentActivity.merge(history, matches, RECENT_ROWS) }
    // Worked out when the history changes, not on every redraw. Null until then.
    val week by produceState<WeekGlance?>(null, history, matches) {
        value = withContext(Dispatchers.Default) {
            ProgressStats.weekGlance(history.map(TrainingSessionDetail::from), matches, currentTimeMillis(), UtcOffsetAt.device)
        }
    }
    val idea = remember { DailyTraining.today() }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    SectionLabel("✦  BADMINTON BUDDY", color = MaterialTheme.colorScheme.primary)
                    Text(
                        "Ready to train, $playerName?",
                        Modifier.semantics { heading() },
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold
                    )
                }
                // Moved out by the button's own margin, so the gear lines up with the cards' edge.
                IconButton(onClick = onOpenSettings, modifier = Modifier.offset(x = 12.dp)) {
                    Icon(Icons.Default.Settings, contentDescription = "Settings")
                }
            }
        }
        item { QuickStartCard(onQuickStartDrill) }
        item { WeekCard(week, onOpenProgress) }
        item {
            TileGrid(
                listOf(
                    TileItem("Start match", Icons.Default.Scoreboard, onOpenScorekeeping),
                    TileItem("Match history", Icons.Default.History, onOpenMatchHistory),
                    TileItem("Warm-up & stretches", Icons.Default.SelfImprovement, onOpenWarmUp),
                    TileItem("My form videos", Icons.Default.Videocam, onOpenPracticeClips),
                    TileItem("Badminton rules", Icons.AutoMirrored.Filled.MenuBook, onOpenRules),
                    TileItem("Equipment guide", Icons.Default.SportsTennis, onOpenEquipment)
                )
            )
        }
        item {
            RowsCard(listOf(idea)) {
                LinkRow(
                    title = it.title,
                    icon = Icons.Default.Lightbulb,
                    overline = "Today's idea",
                    onClick = when (it) {
                        DailyTraining.FOOTWORK -> onOpenFootwork
                        DailyTraining.MATCH -> onOpenScorekeeping
                        DailyTraining.TECHNIQUE -> onOpenTechnique
                    }
                )
            }
        }
        item {
            RecentActivitySection(recentActivity, history.size, onOpenTrainingHistory, onOpenSession, onOpenMatch)
        }
    }
}

/** One tap straight into [QUICK_START_DRILL]; the second line says what that is. */
@Composable
private fun QuickStartCard(onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(containerColor = colors.primary, contentColor = colors.onPrimary)
    ) {
        Row(
            Modifier.fillMaxWidth().padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Surface(shape = CircleShape, color = colors.onPrimary, contentColor = colors.primary) {
                Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.padding(10.dp).size(32.dp))
            }
            Column(Modifier.weight(1f)) {
                Text("Quick start drill", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text(
                    "${QUICK_START_DRILL.targetReps} reps • All ${QUICK_START_DRILL.selectedDirections.size} corners • " +
                        "${formatIntervalSeconds(QUICK_START_DRILL.intervalSeconds.toDouble())} s apart",
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        }
    }
}

/** This week's figures and the speed headline; opens Progress. */
@Composable
private fun WeekCard(week: WeekGlance?, onOpen: () -> Unit) {
    Card(onClick = onOpen, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                SectionLabel("THIS WEEK", Modifier.weight(1f), color = MaterialTheme.colorScheme.primary)
                Chevron()
            }
            if (week != null && !week.hasHistory) {
                Text(
                    "Finish a drill or score a match to see your week, speed and streak here.",
                    style = MaterialTheme.typography.bodyMedium
                )
            } else {
                // Dashes for the moment it takes to load, so nothing jumps.
                fun figure(count: Int?) = count?.toString() ?: "–"
                StatRow(
                    listOf(
                        figure(week?.drills) to if (week?.drills == 1) "Drill" else "Drills",
                        figure(week?.reps) to if (week?.reps == 1) "Rep" else "Reps",
                        figure(week?.matches) to if (week?.matches == 1) "Match" else "Matches",
                        figure(week?.streakDays) to "Day streak"
                    )
                )
                week?.headline?.let { Text(it.text, style = MaterialTheme.typography.bodyMedium) }
            }
        }
    }
}

/** The latest drills and matches in one card. Each row opens its breakdown. */
@Composable
private fun RecentActivitySection(
    entries: List<RecentActivity>,
    drillCount: Int,
    onOpenTrainingHistory: () -> Unit,
    onOpenSession: (Long) -> Unit,
    onOpenMatch: (Long) -> Unit
) {
    val today = LocalDays.epochDay(currentTimeMillis(), UtcOffsetAt.device)
    fun day(entry: RecentActivity) = LocalDays.friendlyDay(LocalDays.epochDay(entry.timestampMillis, UtcOffsetAt.device), today)
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SectionLabel("RECENT ACTIVITY", Modifier.weight(1f).semantics { heading() })
            if (drillCount > 0) TextButton(onClick = onOpenTrainingHistory) { Text("All drills") }
        }
        if (entries.isEmpty()) {
            MutedText("Finish a drill or score a match and it will appear here.")
        } else {
            RowsCard(entries) { entry ->
                when (entry) {
                    is RecentActivity.Drill -> LinkRow(
                        title = RecentActivity.drillTitle(entry.session),
                        icon = Icons.AutoMirrored.Filled.DirectionsRun,
                        detail = "${day(entry)} • ${RecentActivity.drillDetail(entry.session)}",
                        onClick = { onOpenSession(entry.session.id) }
                    )
                    is RecentActivity.Match -> LinkRow(
                        title = RecentActivity.matchTitle(entry.match),
                        icon = Icons.Default.Scoreboard,
                        detail = "${day(entry)} • ${RecentActivity.matchDetail(entry.match)}",
                        onClick = { onOpenMatch(entry.match.id) }
                    )
                }
            }
        }
    }
}
