package com.example.badmintonbuddy

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.EventNote
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Scoreboard
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.badmintonbuddy.db.DrillHistory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

/** The Today tab: today's session as the one main button, a match to finish if there is one, and this week. */
@Composable
fun TodayScreen(
    onQuickStartDrill: () -> Unit,
    /** Starts a focus drill on the corner at the given pace (seconds per move). */
    onTrainCorner: (CourtDirection, Float) -> Unit,
    onOpenScoreboard: () -> Unit,
    onOpenProgress: () -> Unit,
    /** Opens the plan's next session at its warm-up. */
    onStartPlanSession: (PlanEnrollment) -> Unit,
    onOpenPlan: () -> Unit
) {
    val playerName by SettingsRepository.playerName.collectAsState()
    // Null until loaded, so the main button can't change under the player's finger.
    val history by rememberStored<List<DrillHistory>?>(null, whenClosed = emptyList()) { observeAllDrills() }
    val matches by rememberStored<List<SavedMatch>?>(null, whenClosed = emptyList()) { this.matches.observeAll() }
    // The active plan, or an empty list without one. Null until loaded.
    val plan by rememberStored<List<ActivePlan>?>(null, whenClosed = emptyList()) { plans.observeActivePlan().map(::listOfNotNull) }
    val played by rememberStored<List<PlayedPlanSession>?>(null, whenClosed = emptyList()) { plans.observePlayed() }
    val goalDays by SettingsRepository.weeklyGoalDays.collectAsState()
    // Worked out when the history changes, not on every redraw. Null until then.
    val figures by produceRetained<TodayFigures?>(null, history, matches, plan, played, goalDays) {
        val drills = history ?: return@produceRetained
        val scored = matches ?: return@produceRetained
        val planSessions = played ?: return@produceRetained
        val active = plan ?: return@produceRetained
        value = withContext(Dispatchers.Default) {
            TodayFigures.of(drills.map(TrainingSessionDetail::from), scored, active.firstOrNull(), planSessions.map { it.log }, goalDays)
        }
    }
    val scoreboard = scorekeepingViewModel()
    val unfinished = remember(scoreboard.score, scoreboard.names, matches) {
        UnfinishedMatch.of(scoreboard.score, scoreboard.names, matches.orEmpty(), currentTimeMillis())
    }
    val list = rememberLazyListState()
    ScrollToTopOnReselect(list)

    LazyColumn(
        state = list,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Column {
                SectionLabel("✦  BADMINTON BUDDY", color = MaterialTheme.colorScheme.primary)
                TabTitle("Ready to train, ${playerName.ifBlank { "Player" }}?")
            }
        }
        item {
            TodayCards(
                session = figures?.session,
                today = figures?.today ?: 0L,
                isNew = figures?.week?.hasHistory == false,
                unfinished = unfinished,
                onQuickStartDrill = onQuickStartDrill,
                onTrainCorner = onTrainCorner,
                onOpenScoreboard = onOpenScoreboard,
                onStartPlanSession = onStartPlanSession,
                onOpenPlan = onOpenPlan,
                onContinueMatch = { match ->
                    match.saved?.let { scoreboard.loadMatch(it, addSet = false) }
                    onOpenScoreboard()
                }
            )
        }
        item { WeekCard(figures?.week, onOpenProgress) }
    }
}

/** What Today works out from the history. */
private class TodayFigures(val week: WeekGlance, val session: TodaysSession, val today: Long) {
    companion object {
        fun of(
            sessions: List<TrainingSessionDetail>, matches: List<SavedMatch>, plan: ActivePlan?, played: List<PlanSessionLog>, goalDays: Int
        ): TodayFigures {
            val now = currentTimeMillis()
            val tz = UtcOffsetAt.device
            val today = LocalDays.epochDay(now, tz)
            return TodayFigures(
                week = ProgressStats.weekGlance(sessions, matches, now, tz, goalDays, played),
                session = TodaysSession.of(sessions, matches, today, tz, plan),
                today = today
            )
        }
    }
}

/**
 * [session] as Today's one main button, with a match to continue and Quick start (when it isn't the main button
 * itself) as rows under it. Null, while the history loads, is the empty card. [isNew] points a new player to
 * their first drill.
 */
@Composable
private fun TodayCards(
    session: TodaysSession?,
    today: Long,
    isNew: Boolean,
    unfinished: UnfinishedMatch?,
    onQuickStartDrill: () -> Unit,
    onTrainCorner: (CourtDirection, Float) -> Unit,
    onOpenScoreboard: () -> Unit,
    onStartPlanSession: (PlanEnrollment) -> Unit,
    onOpenPlan: () -> Unit,
    onContinueMatch: (UnfinishedMatch) -> Unit
) {
    val quickStart = "${QUICK_START_DRILL.targetReps} reps • All ${QUICK_START_DRILL.selectedDirections.size} corners • " +
        "${formatIntervalSeconds(QUICK_START_DRILL.intervalSeconds.toDouble())} s apart"
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        when (session) {
            null -> MainCard("", "", Icons.Default.PlayArrow, onClick = null)
            TodaysSession.QuickStart -> MainCard(
                QUICK_START, quickStart, Icons.Default.PlayArrow,
                overline = if (isNew) "YOUR FIRST DRILL" else null,
                onClick = onQuickStartDrill
            )
            is TodaysSession.WeakestCorner -> MainCard(
                title = "Train ${cornerNaming().name(session.corner)}",
                detail = "${ProgressText.percent(session.gap)} slower than your ${cornerNaming().name(session.corner.opposite)}\n${QUICK_START_DRILL.targetReps} reps with extra calls there",
                icon = Icons.Default.PlayArrow,
                overline = TODAYS_SESSION
            ) { onTrainCorner(session.corner, session.paceSeconds) }
            is TodaysSession.Match -> MainCard(
                title = "Play a match",
                detail = if (session.everPlayed) "You haven't scored one for two weeks." else "Score your first one here.",
                icon = Icons.Default.Scoreboard,
                overline = TODAYS_SESSION,
                onClick = onOpenScoreboard
            )
            is TodaysSession.Plan -> session.enrollment.let { plan ->
                val seconds = plan.plan.sessionSeconds(session.session, plan.nextStep, plan.state.paceTenths)
                MainCard(
                    title = session.session.title,
                    detail = "${planPlaceText(plan.state, plan.days)}\n${sessionLengthText(seconds)}",
                    icon = Icons.Default.PlayArrow,
                    overline = if (session.day == null || session.day == today) TODAYS_SESSION
                    else "NEXT SESSION • ${sessionDayText(session.day, today).uppercase()}",
                    action = "Start"
                ) { onStartPlanSession(plan) }
            }
        }
        val rows = listOfNotNull<@Composable () -> Unit>(
            unfinished?.let { match ->
                {
                    LinkRow("Continue match", Icons.Default.Scoreboard, detail = "${match.players}\n${match.score}") { onContinueMatch(match) }
                }
            },
            when (session) {
                null -> null
                is TodaysSession.Plan -> {
                    { LinkRow("Your training plan", Icons.AutoMirrored.Filled.EventNote, detail = planProgressText(session.enrollment), onClick = onOpenPlan) }
                }
                else -> {
                    { LinkRow("Follow a training plan", Icons.AutoMirrored.Filled.EventNote, detail = "4 weeks that adapt to how you do", onClick = onOpenPlan) }
                }
            },
            if (session == null || session == TodaysSession.QuickStart) null else {
                { LinkRow(QUICK_START, Icons.Default.PlayArrow, detail = quickStart, onClick = onQuickStartDrill) }
            }
        )
        if (rows.isNotEmpty()) RowsCard(rows) { it() }
    }
}

private const val QUICK_START = "Quick start drill"
private const val TODAYS_SESSION = "TODAY'S SESSION"

/** The strongest thing on Today: one tap and it starts. [action] says so under the icon. */
@Composable
private fun MainCard(
    title: String,
    detail: String,
    icon: ImageVector,
    overline: String? = null,
    action: String? = null,
    onClick: (() -> Unit)?
) {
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
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Surface(shape = CircleShape, color = colors.onPrimary, contentColor = colors.primary) {
                    Icon(icon, contentDescription = null, modifier = Modifier.padding(10.dp).size(32.dp))
                }
                action?.let { Text(it, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold) }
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
                "Your week, speed and streak show here after your first drill or match.",
                style = MaterialTheme.typography.bodyMedium
            )
        } else {
            // Dashes for the moment it takes to load, so nothing jumps.
            fun figure(count: Int?) = count?.toString() ?: "–"
            StatRow(
                listOf(
                    figure(week?.sessions) to if (week?.sessions == 1) "Session" else "Sessions",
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
