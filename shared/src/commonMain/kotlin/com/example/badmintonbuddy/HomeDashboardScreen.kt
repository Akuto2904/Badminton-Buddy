package com.example.badmintonbuddy

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.TextButton
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.badmintonbuddy.db.DrillHistory
import androidx.compose.runtime.produceState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.withContext

private const val WEEK_MILLIS = 7L * 24L * 60L * 60L * 1000L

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
    val repository = DatabaseProvider.repository
    val history by remember(repository) {
        repository?.observeAllDrills() ?: flowOf(emptyList<DrillHistory>())
    }.collectAsState(initial = emptyList())
    val matches by remember(repository) {
        repository?.matches?.observeAll() ?: flowOf(emptyList())
    }.collectAsState(initial = emptyList())
    val recentActivity = remember(history, matches) { RecentActivity.merge(history, matches) }
    var progressExpanded by rememberSaveable { mutableStateOf(false) }
    val now = currentTimeMillis()
    val weeklyHistory = history.filter { it.completedAtMillis >= now - WEEK_MILLIS }
    val skillLevel by SettingsRepository.skillLevel.collectAsState()
    val today = remember { DailyTraining.today() }
    // Progress card: the 4-week speed headline if there is one, otherwise the current streak.
    val progressGlance by produceState<Pair<Headline?, Int>>(null to 0, history, matches) {
        value = withContext(Dispatchers.Default) {
            val tz = UtcOffsetAt.device
            val todayDay = LocalDays.epochDay(currentTimeMillis(), tz)
            val activeDays = (history.map { it.completedAtMillis } +
                matches.flatMap { listOf(it.createdAtMillis, it.updatedAtMillis) })
                .map { LocalDays.epochDay(it, tz) }.toSet()
            ProgressStats.headline(history.map(TrainingSessionDetail::from), todayDay, tz) to
                ProgressStats.currentStreak(activeDays, todayDay)
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text(
                            "✦  BADMINTON BUDDY",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text("YOUR TRAINING HOME", style = MaterialTheme.typography.labelSmall)
                    }
                    IconButton(onClick = onOpenSettings) {
                        Icon(Icons.Default.Settings, contentDescription = "Settings")
                    }
                }
                Text(
                    "Ready for your next session, $playerName?",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    "Build consistency one rally at a time.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        item {
            // One tap straight into a default footwork drill; no setup needed.
            Button(
                onClick = onQuickStartDrill,
                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                ),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp)
            ) {
                Icon(Icons.Default.PlayArrow, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(
                    "Quick Start Drill",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        item {
            ProgressHomeCard(
                headline = progressGlance.first,
                currentStreakDays = progressGlance.second,
                onOpen = onOpenProgress
            )
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SectionEyebrow("TODAY’S TRAINING")
                TodaysTrainingCard(
                    training = today,
                    skillLevel = skillLevel,
                    onClick = when (today) {
                        DailyTraining.FOOTWORK -> onOpenFootwork
                        DailyTraining.MATCH -> onOpenScorekeeping
                        DailyTraining.TECHNIQUE -> onOpenTechnique
                    }
                )
            }
        }

        item { DashboardLinkCard("BADMINTON RULES", "Lines, serves, net calls & common faults", onOpenRules) }
        item { DashboardLinkCard("START MATCH", "Live scoreboard with sets & BWF scoring", onOpenScorekeeping) }
        item { DashboardLinkCard("MATCH HISTORY", "Past matches & head-to-head records", onOpenMatchHistory) }
        item { DashboardLinkCard("WARM-UP & STRETCHES", "Dynamic warm-up, cool-down & guided timers", onOpenWarmUp) }
        item { DashboardLinkCard("MY FORM VIDEOS", "Record & review private practice clips", onOpenPracticeClips) }
        item { DashboardLinkCard("EQUIPMENT GUIDE", "Racquets, strings, shoes & shuttles for your level", onOpenEquipment) }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SectionEyebrow("RECENT ACTIVITY")
                if (recentActivity.isEmpty()) {
                    Text(
                        "Finish a drill or score a match and it will appear here.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                recentActivity.forEach { entry ->
                    when (entry) {
                        is RecentActivity.Drill -> ActivityRow(
                            kind = "FOOTWORK",
                            timestampMillis = entry.timestampMillis,
                            title = RecentActivity.drillSummary(entry.session),
                            detail = RecentActivity.drillStats(entry.session),
                            onClick = { onOpenSession(entry.session.id) }
                        )
                        is RecentActivity.Match -> ActivityRow(
                            kind = if (entry.match.completed) "MATCH" else "MATCH • IN PROGRESS",
                            timestampMillis = entry.timestampMillis,
                            title = "${entry.match.label(Side.A)} vs ${entry.match.label(Side.B)}",
                            detail = RecentActivity.matchSummary(entry.match),
                            onClick = { onOpenMatch(entry.match.id) }
                        )
                    }
                }
            }
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SectionEyebrow("YOUR WEEKLY PROGRESS")
                Card(
                    onClick = { progressExpanded = !progressExpanded },
                    modifier = Modifier.fillMaxWidth().semantics {
                        stateDescription = if (progressExpanded) "Expanded" else "Collapsed"
                    }
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(start = 18.dp, end = 8.dp, top = 18.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.SpaceEvenly) {
                                ProgressMetric(weeklyHistory.size.toString(), "Sessions")
                                ProgressMetric(
                                    weeklyHistory.sumOf { it.totalReps }.toString(),
                                    "Footwork reps"
                                )
                            }
                            Icon(
                                if (progressExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                contentDescription = if (progressExpanded) "Hide previous sessions" else "Show previous sessions",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                        if (weeklyHistory.isEmpty() && !progressExpanded) {
                            Text(
                                "Finish a drill to start building your weekly history.",
                                modifier = Modifier.padding(horizontal = 18.dp),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (progressExpanded) {
                            PreviousSessions(
                                sessions = history.take(PREVIOUS_SESSION_LIMIT).map(TrainingSessionDetail::from),
                                totalSessions = history.size,
                                onOpenSession = onOpenSession,
                                onOpenTrainingHistory = onOpenTrainingHistory
                            )
                        } else {
                            Text(
                                "Tap to see previous footwork sessions",
                                modifier = Modifier.padding(start = 18.dp, end = 18.dp, bottom = 18.dp),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }
        }
    }
}

private const val PREVIOUS_SESSION_LIMIT = 5

/** Recent Activity entry; the whole row opens the session or match detail. */
@Composable
private fun ActivityRow(kind: String, timestampMillis: Long, title: String, detail: String, onClick: () -> Unit) {
    OutlinedCard(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    "$kind • ${PracticeClipStore.formatDate(timestampMillis)}",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text("›", style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.primary)
        }
    }
}

/** Expanded part of the progress card: previous footwork sessions plus a link to the full history. */
@Composable
private fun PreviousSessions(
    sessions: List<TrainingSessionDetail>,
    totalSessions: Int,
    onOpenSession: (Long) -> Unit,
    onOpenTrainingHistory: () -> Unit
) {
    Column(
        Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        HorizontalDivider()
        Text(
            "Previous footwork sessions",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold
        )
        if (sessions.isEmpty()) {
            Text(
                "No footwork sessions yet. Finish a drill to see it here.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        sessions.forEach { session ->
            ActivityRow(
                kind = "FOOTWORK",
                timestampMillis = session.completedAtMillis,
                title = RecentActivity.drillSummary(session),
                detail = RecentActivity.drillStats(session),
                onClick = { onOpenSession(session.id) }
            )
        }
        TextButton(onClick = onOpenTrainingHistory) {
            Text(if (totalSessions > sessions.size) "View all $totalSessions sessions in Training History" else "Open Training History")
        }
    }
}

/** The whole card is the tap target; the pill at the bottom is a visual cue, not a separate button. */
@Composable
private fun TodaysTrainingCard(training: DailyTraining, skillLevel: String, onClick: () -> Unit) {
    val subtitle = if (training == DailyTraining.FOOTWORK) {
        "Shadow movement • $skillLevel • Set your own pace"
    } else {
        training.subtitle
    }
    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primary)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                "RECOMMENDED",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.8f)
            )
            Text(
                training.title,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onPrimary
            )
            Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onPrimary)
            Surface(
                shape = RoundedCornerShape(50),
                color = MaterialTheme.colorScheme.onPrimary,
                contentColor = MaterialTheme.colorScheme.primary
            ) {
                Text(
                    "${training.action}  ›",
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable
private fun DashboardLinkCard(eyebrow: String, description: String, onClick: () -> Unit) {
    Card(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                SectionEyebrow(eyebrow)
                Text(description, style = MaterialTheme.typography.bodyLarge)
            }
            Text("›", style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.primary)
        }
    }
}

@Composable
private fun SectionEyebrow(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

@Composable
private fun ProgressMetric(value: String, label: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(value, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
