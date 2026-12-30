package com.example.badmintonbuddy

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.badmintonbuddy.db.DrillHistory
import kotlinx.coroutines.launch

const val TRAINING_PLAN_DESTINATION = "Training plan"

/** Something the player confirms first. */
private enum class PlanAction { REPEAT_WEEK, RESTART, STOP }

/**
 * The player's training plan: where they are, the next session, the days, and the sessions so far. Without an
 * active plan it is where one is chosen, under the result of a plan that was just finished.
 */
@Composable
internal fun TrainingPlanScreen(
    onBack: () -> Unit,
    onStartSession: (PlanEnrollment) -> Unit,
    onSetUp: (TrainingPlan) -> Unit,
    onChangeSchedule: () -> Unit,
    /** Opens a drill of the training history. */
    onOpenDrill: (id: Long) -> Unit
) {
    // Null until loaded.
    val all by rememberStored<List<PlanEnrollment>?>(null, whenClosed = emptyList()) { plans.observeAll() }
    val active = all?.firstOrNull { it.status == PlanStatus.ACTIVE }
    val shown = active ?: all?.firstOrNull()?.takeIf { it.status == PlanStatus.FINISHED }
    val logs by rememberStored(emptyList(), shown?.id) { plans.observeLogs(shown?.id.orEmpty()) }
    val drills by rememberStored(emptyList()) { observeAllDrills() }
    val level by SettingsRepository.skillLevel.collectAsState()
    var asking by rememberSaveable { mutableStateOf<PlanAction?>(null) }

    Scaffold(
        bottomBar = {
            if (active != null) {
                Button(
                    onClick = { onStartSession(active) },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp).heightIn(min = 60.dp),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Icon(Icons.Default.PlayArrow, contentDescription = null)
                    Text("Start session", Modifier.padding(start = 10.dp), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                }
            }
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(innerPadding),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item { ScreenHeader(TRAINING_PLAN_DESTINATION, onBack) }
            if (all == null) return@LazyColumn
            if (active != null) {
                item { ProgressCard(active) }
                item { UpNextCard(active) }
                item { ScheduleRow(active, onChangeSchedule) }
            } else {
                if (shown != null) {
                    item { FinishedPlanCard(shown, logs) }
                    item {
                        // The dialog explains it, as for an active plan.
                        OutlinedButton(onClick = { asking = PlanAction.REPEAT_WEEK }) { Text("Repeat last week") }
                    }
                }
                val suggested = if (shown != null) PlanSummary.of(shown.plan, shown.state, logs, emptyList()).suggested
                else TrainingPlans.ALL.firstOrNull { it.level == level } ?: TrainingPlans.BEGINNER
                item { SectionLabel("CHOOSE A PLAN", Modifier.semantics { heading() }) }
                items(TrainingPlans.ALL, key = { it.id }) { PlanChoiceCard(it, suggested = it.id == suggested.id, onSetUp) }
            }
            item { HowItAdaptsCard() }
            if (shown != null && logs.isNotEmpty()) {
                item { SectionLabel("SESSIONS SO FAR", Modifier.semantics { heading() }) }
                items(logs.asReversed(), key = { "session-${it.id}" }) { SessionLogCard(shown, it, drills, onOpenDrill) }
            }
            if (active != null) {
                item {
                    ExpandableCard("Change your plan", "Repeat a week, restart, or pick another") {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            repeatWeekLabel(active)?.let { label ->
                                OutlinedButton(onClick = { asking = PlanAction.REPEAT_WEEK }) { Text(label) }
                            }
                            OutlinedButton(onClick = { asking = PlanAction.RESTART }) { Text("Restart plan") }
                            OutlinedButton(onClick = { asking = PlanAction.STOP }) { Text("Stop plan") }
                        }
                        MutedText("Or start another plan. It takes the place of this one.")
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TrainingPlans.ALL.filter { it.id != active.plan.id }.forEach { other ->
                                OutlinedButton(onClick = { onSetUp(other) }) { Text(other.title) }
                            }
                        }
                    }
                }
            }
        }
    }

    val question = asking
    if (question != null && shown != null) PlanActionDialog(question, shown) { asking = null }
}

@Composable
private fun ProgressCard(plan: PlanEnrollment) {
    val (done, total) = planPosition(plan)
    TitledCard(plan.plan.title, spacing = 8.dp) {
        // The line under it says the same.
        LinearProgressIndicator(progress = { done.toFloat() / total }, modifier = Modifier.fillMaxWidth().clearAndSetSemantics { })
        MutedText("$done of $total sessions done")
    }
}

/** The next session, drill by drill, and its pace. */
@Composable
private fun UpNextCard(plan: PlanEnrollment) {
    val session = plan.nextSession ?: return
    TitledCard("Next: ${session.title}", spacing = 8.dp) {
        MutedText("${planPlaceText(plan.state, plan.days)}\n${sessionLengthText(plan.plan.sessionSeconds(session, plan.nextStep, plan.state.paceTenths))}")
        DrillList(session, plan.nextDrills())
        PlanPaceStepper(plan)
    }
}

@Composable
private fun DrillList(session: PlanSession, drills: List<DrillConfig>) {
    session.blocks.zip(drills).forEach { (block, drill) ->
        Column(Modifier.semantics(mergeDescendants = true) { }) {
            Text(block.title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
            MutedText(planDrillText(drill))
        }
    }
}

@Composable
private fun ScheduleRow(plan: PlanEnrollment, onChange: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        RowsCard(listOf(plan)) { LinkRow("Days and reminder", detail = scheduleText(it), onClick = onChange) }
        if (plan.reminderMinute != null) PlanNotificationHint()
    }
}

/** One session that was played, with a way to each of its drills in the training history. */
@Composable
private fun SessionLogCard(plan: PlanEnrollment, log: PlanSessionLog, drills: List<DrillHistory>, onOpenDrill: (Long) -> Unit) {
    val tz = UtcOffsetAt.device
    val session = plan.plan.weeks.getOrNull(log.week)?.sessions?.getOrNull(log.session)
    val day = LocalDays.friendlyDay(LocalDays.epochDay(log.finishedAtMillis, tz), LocalDays.epochDay(currentTimeMillis(), tz))
    val result = listOfNotNull(
        day,
        "Ended early".takeUnless { log.completed },
        log.keepUp?.text,
        log.feel?.let { "Felt ${it.label.lowercase()}" }
    ).joinToString(" • ")
    ExpandableCard("Week ${log.week + 1} · Session ${log.session + 1}: ${session?.title.orEmpty()}", result) {
        MutedText("${paceText(log.paceTenths)} between calls")
        // Found by the time it finished: a restored backup gives the rows new ids. A deleted one is left out.
        val played = log.drillTimes.mapIndexedNotNull { index, time ->
            drills.firstOrNull { it.completedAtMillis == time }?.let { index to it }
        }
        if (played.isEmpty()) MutedText("Its drills are no longer in your training history.")
        played.forEach { (index, drill) ->
            LinkRow(session?.blocks?.getOrNull(index)?.title ?: "Drill ${index + 1}", detail = counted(drill.totalReps, "rep")) { onOpenDrill(drill.id) }
        }
    }
}

/** What the finished plan achieved. */
@Composable
internal fun FinishedPlanCard(plan: PlanEnrollment, logs: List<PlanSessionLog>) {
    val drills by rememberStored(emptyList()) { observeAllDrills() }
    val summary = remember(plan, logs, drills) { PlanSummary.of(plan.plan, plan.state, logs, drills.map(TrainingSessionDetail::from)) }
    TitledCard("${plan.plan.title} finished") {
        FactRows(planSummaryFigures(summary).map { (value, label) -> label to value })
        Text(suggestionText(plan.plan, summary.suggested), style = MaterialTheme.typography.bodyMedium)
    }
}

/** A plan to choose. The [suggested] one has the strong button. */
@Composable
private fun PlanChoiceCard(plan: TrainingPlan, suggested: Boolean, onSetUp: (TrainingPlan) -> Unit) {
    val first = plan.weeks.first().sessions.first()
    val minutes = (plan.sessionSeconds(first, 0, plan.startPaceTenths) + 30) / 60
    TitledCard(plan.title, spacing = 8.dp) {
        if (suggested) SectionLabel("SUGGESTED FOR YOU", color = MaterialTheme.colorScheme.primary)
        MutedText("${plan.weeks.size} weeks, 2 to 4 days a week. Sessions from about $minutes min, starting at ${paceText(plan.startPaceTenths)} between calls.")
        val label = "Choose ${plan.level}"
        if (suggested) Button(onClick = { onSetUp(plan) }) { Text(label) } else OutlinedButton(onClick = { onSetUp(plan) }) { Text(label) }
    }
}

@Composable
private fun HowItAdaptsCard() {
    ExpandableCard("How a plan adapts to you") {
        BulletText("After each session, your speed to every corner is compared with your own usual speed there.")
        BulletText("You also say how it felt. If it was too easy and your speed held up, the next session is a little faster.")
        BulletText("If you struggled, or say it was too hard, it is a little slower. The pace never changes during a session.")
        BulletText("Sessions you handle well get more reps, random timing and fake calls when they come round again.")
        BulletText("Carry your phone in a pocket so it can measure you. If it can't, your answer decides.")
        BulletText("Miss a day and nothing is lost: the next session waits for you.")
    }
}

@Composable
private fun PlanActionDialog(action: PlanAction, plan: PlanEnrollment, onClose: () -> Unit) {
    val scope = rememberCoroutineScope()
    val week = PlanProgress.weekToRepeat(plan.state)
    val (title, text, button) = when (action) {
        PlanAction.REPEAT_WEEK -> Triple(
            "Repeat week ${(week ?: 0) + 1}?", "You go back to its first session. Your pace stays as it is now.", "Repeat"
        )
        PlanAction.RESTART -> Triple(
            "Restart ${plan.plan.title}?",
            "You go back to week 1 and the starting pace of ${paceText(plan.plan.startPaceTenths)}. Drills you've done stay in your history.", "Restart"
        )
        PlanAction.STOP -> Triple(
            "Stop ${plan.plan.title}?", "Its reminders stop. Drills you've done stay in your history, but you can't pick the plan up where you left it.", "Stop plan"
        )
    }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = {
            TextButton(onClick = {
                scope.launch {
                    planChange {
                        when (action) {
                            PlanAction.REPEAT_WEEK -> it.repeatWeek(plan.id)
                            PlanAction.RESTART -> it.restart(plan.id)
                            PlanAction.STOP -> it.stop(plan.id)
                        }
                    }
                    onClose()
                }
            }) { Text(button) }
        },
        dismissButton = { TextButton(onClick = onClose) { Text("Cancel") } }
    )
}
