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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.badmintonbuddy.db.DrillHistory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val RECENT_ROWS = 3

/** The Home tab: today's session, this week, the rest of the app as tiles, and the latest drills and matches. */
@Composable
fun HomeDashboardScreen(
    playerName: String,
    onQuickStartDrill: () -> Unit,
    /** Starts a focus drill on the corner at the given pace (seconds per move). */
    onTrainCorner: (CourtDirection, Float) -> Unit,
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
    // Null until loaded, so the main button can't change under the player's finger.
    val history by rememberStored<List<DrillHistory>?>(null, whenClosed = emptyList()) { observeAllDrills() }
    val matches by rememberStored<List<SavedMatch>?>(null, whenClosed = emptyList()) { this.matches.observeAll() }
    val recentActivity = remember(history, matches) { RecentActivity.merge(history.orEmpty(), matches.orEmpty(), RECENT_ROWS) }
    val goalDays by SettingsRepository.weeklyGoalDays.collectAsState()
    // Worked out when the history changes, not on every redraw. Null until then.
    val figures by produceState<HomeFigures?>(null, history, matches, goalDays) {
        val drills = history ?: return@produceState
        val played = matches ?: return@produceState
        value = withContext(Dispatchers.Default) { HomeFigures.of(drills.map(TrainingSessionDetail::from), played, goalDays) }
    }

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
        item { TodayCards(figures?.session, onQuickStartDrill, onTrainCorner, onOpenScorekeeping) }
        item { WeekCard(figures?.week, onOpenProgress) }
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
            RecentActivitySection(recentActivity, history.orEmpty().size, onOpenTrainingHistory, onOpenSession, onOpenMatch)
        }
    }
}

/** What Home works out from the history. */
private class HomeFigures(val week: WeekGlance, val session: TodaysSession) {
    companion object {
        fun of(sessions: List<TrainingSessionDetail>, matches: List<SavedMatch>, goalDays: Int): HomeFigures {
            val now = currentTimeMillis()
            val tz = UtcOffsetAt.device
            return HomeFigures(
                week = ProgressStats.weekGlance(sessions, matches, now, tz, goalDays),
                session = TodaysSession.of(sessions, matches, LocalDays.epochDay(now, tz), tz)
            )
        }
    }
}

/**
 * [session] as Home's one main button. When it isn't Quick start itself, Quick start follows as a row.
 * Null, while the history loads, is the empty card.
 */
@Composable
private fun TodayCards(
    session: TodaysSession?,
    onQuickStartDrill: () -> Unit,
    onTrainCorner: (CourtDirection, Float) -> Unit,
    onOpenScorekeeping: () -> Unit
) {
    val quickStart = "${QUICK_START_DRILL.targetReps} reps • All ${QUICK_START_DRILL.selectedDirections.size} corners • " +
        "${formatIntervalSeconds(QUICK_START_DRILL.intervalSeconds.toDouble())} s apart"
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        when (session) {
            null -> MainCard("", "", Icons.Default.PlayArrow, onClick = null)
            TodaysSession.QuickStart -> MainCard(QUICK_START, quickStart, Icons.Default.PlayArrow, onClick = onQuickStartDrill)
            is TodaysSession.SlowestCorner -> MainCard(
                title = "Train ${cornerNaming().name(session.corner)}",
                detail = "Your slowest corner, ${formatSpeed(session.averageMs)} on average. ${QUICK_START_DRILL.targetReps} reps, with extra calls there.",
                icon = Icons.Default.PlayArrow,
                overline = TODAYS_SESSION
            ) { onTrainCorner(session.corner, session.paceSeconds) }
            is TodaysSession.Match -> MainCard(
                title = "Play a match",
                detail = if (session.everPlayed) "You haven't scored one for two weeks." else "Score your first one here.",
                icon = Icons.Default.Scoreboard,
                overline = TODAYS_SESSION,
                onClick = onOpenScorekeeping
            )
        }
        if (session != null && session != TodaysSession.QuickStart) {
            RowsCard(listOf(QUICK_START)) { LinkRow(it, Icons.Default.PlayArrow, detail = quickStart, onClick = onQuickStartDrill) }
        }
    }
}

private const val QUICK_START = "Quick start drill"
private const val TODAYS_SESSION = "TODAY'S SESSION"

/** The strongest thing on Home: one tap and it starts. */
@Composable
private fun MainCard(title: String, detail: String, icon: ImageVector, overline: String? = null, onClick: (() -> Unit)?) {
    val colors = MaterialTheme.colorScheme
    Card(
        onClick = { onClick?.invoke() },
        enabled = onClick != null,
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(
            containerColor = colors.primary, contentColor = colors.onPrimary,
            disabledContainerColor = colors.primary, disabledContentColor = colors.onPrimary
        )
    ) {
        Row(
            Modifier.fillMaxWidth().padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Surface(shape = CircleShape, color = colors.onPrimary, contentColor = colors.primary) {
                Icon(icon, contentDescription = null, modifier = Modifier.padding(10.dp).size(32.dp))
            }
            Column(Modifier.weight(1f)) {
                overline?.let { SectionLabel(it, color = colors.onPrimary) }
                Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text(detail, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

/** This week's figures, the weekly goal and the speed headline; opens Progress. */
@Composable
private fun WeekCard(week: WeekGlance?, onOpen: () -> Unit) {
    FiguresCard("THIS WEEK", onOpen) {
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
            week?.let { WeeklyGoalRow(it.weeklyGoal) }
            week?.headline?.let { Text(it.text, style = MaterialTheme.typography.bodyMedium) }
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
