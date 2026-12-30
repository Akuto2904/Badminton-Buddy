package com.example.badmintonbuddy

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.launch

/** A plan session while its drills aren't running: the warm-up, the cool-down or the summary. */
@Composable
internal fun PlanSessionScreen(run: PlanRun, runner: PlanSessionRunner) {
    when (run.stage) {
        PlanStage.WARM_UP -> PlanRoutineScreen(run, RoutinePhase.WARM_UP, onBack = runner::onBack, onNext = runner::startDrills)
        PlanStage.COOL_DOWN -> PlanRoutineScreen(run, RoutinePhase.COOL_DOWN, onBack = null, onNext = runner::showSummary)
        PlanStage.SUMMARY -> run.result?.let { PlanSessionSummary(run, it, onDone = runner::close) }
        // The drills have the screen to themselves.
        PlanStage.DRILLS -> Unit
    }
}

/** The warm-up or cool-down of a plan session. It can be skipped at any time. */
@Composable
private fun PlanRoutineScreen(run: PlanRun, phase: RoutinePhase, onBack: (() -> Unit)?, onNext: () -> Unit) {
    // Its own for each session, so it always starts at the first exercise.
    val viewModel: WarmUpViewModel = viewModel(key = "plan-$phase-${run.startedAtMillis}") { WarmUpViewModel(phase) }
    val warmUp = phase == RoutinePhase.WARM_UP
    val place = planPlaceText(run.played.state, run.played.days)
    val title = if (warmUp) run.played.nextSession?.title.orEmpty() else if (run.result?.completed == true) "Drills done" else "Drills ended"
    val drills = run.played.nextDrills().size
    RoutineScreen(
        viewModel,
        above = listOf {
            Column {
                if (onBack != null) ScreenHeader(title, onBack) else TabTitle(title)
                MutedText(if (warmUp) "$place. Warm up first, then ${counted(drills, "drill")}." else "Cool down before you stop.")
            }
        },
        below = {
            val over = viewModel.isOver
            val text = if (warmUp) (if (over) "Start the drills" else "Skip to the drills") else if (over) "See how it went" else "Skip the cool-down"
            val modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 10.dp).heightIn(min = 52.dp)
            // The main button only once there is nothing left to do here.
            if (over) Button(onNext, modifier, shape = RoundedCornerShape(16.dp)) { Text(text) }
            else OutlinedButton(onNext, modifier, shape = RoundedCornerShape(16.dp)) { Text(text) }
        }
    )
}

/** Asked while the drills are paused: one stray tap shouldn't cost the session. */
@Composable
internal fun EndPlanSessionDialog(onAnswer: (end: Boolean) -> Unit) {
    AlertDialog(
        onDismissRequest = { onAnswer(false) },
        title = { Text("End this session?") },
        text = { Text("What you've done is saved. The session comes up again next time.") },
        confirmButton = { TextButton(onClick = { onAnswer(true) }) { Text("End session") } },
        dismissButton = { TextButton(onClick = { onAnswer(false) }) { Text("Keep going") } }
    )
}

/** How the session went, what it does to the next one, and the figures. The pace can be changed by hand. */
@Composable
private fun PlanSessionSummary(run: PlanRun, result: PlanResult, onDone: () -> Unit) {
    val id = run.played.id
    val enrollment by rememberStored<PlanEnrollment?>(null, id) { plans.observe(id) }
    val logs by rememberStored(emptyList(), id) { plans.observeLogs(id) }
    // From the database, because the answer to "How did it feel?" is added there.
    val log = result.log?.let { saved -> logs.firstOrNull { it.id == saved.id } ?: saved }
    val plan = enrollment

    Scaffold(
        bottomBar = {
            Button(
                onDone,
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp).heightIn(min = 56.dp),
                shape = RoundedCornerShape(16.dp)
            ) { Text("Done") }
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(innerPadding),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item { ResultCard(run, result, log) }
            if (result.saveFailed) item { WarningText("This session couldn't be saved to your plan, so it comes up again.") }
            if (log != null) item { FeelCard(id, log) }
            if (plan != null && log != null) {
                if (plan.status == PlanStatus.FINISHED) item { FinishedPlanCard(plan, logs) } else item { NextSessionCard(plan, logs) }
            }
            item { SessionFigures(run, result) }
        }
    }
}

@Composable
private fun ResultCard(run: PlanRun, result: PlanResult, log: PlanSessionLog?) {
    val colors = MaterialTheme.colorScheme
    Card(
        Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = colors.primaryContainer, contentColor = colors.onPrimaryContainer)
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (result.completed) "Session complete" else "Session ended early",
                    Modifier.weight(1f).semantics {
                        heading()
                        liveRegion = LiveRegionMode.Polite
                    },
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold
                )
                Box(Modifier.size(48.dp)) { log?.let { SharePlanWorkoutIcon(it.id) } }
            }
            Text(planPositionText(run.played.plan, run.played.state, run.played.days).orEmpty(), style = MaterialTheme.typography.bodyLarge)
            log?.keepUp?.let { Text("${it.text}.", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold) }
            val changes = log?.let { listOfNotNull(paceChangeText(run.played.plan, it), stepChangeText(run.played.plan, it)) }.orEmpty()
            if (changes.isNotEmpty()) Text(changes.joinToString(" "), style = MaterialTheme.typography.bodyMedium)
        }
    }
}

/** Asked after every session: a plan only gets faster when the player says it was too easy. */
@Composable
private fun FeelCard(enrollmentId: String, log: PlanSessionLog) {
    val scope = rememberCoroutineScope()
    TitledCard("How did it feel?", spacing = 8.dp) {
        val feel = log.feel
        if (feel != null) {
            Text("${feel.label}. Thanks, your plan takes that into account.", Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        } else {
            MutedText(
                if (log.keepUp != null) "Your plan only speeds up when you say it was too easy and your speed held up."
                else "Your movement wasn't measured this time, so your answer alone sets the next pace. Keep the phone in a pocket or in your hand to have it measured."
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SessionFeel.entries.forEach { answer ->
                    OutlinedButton(onClick = {
                        scope.launch { planChange { it.setFeel(enrollmentId, log.id, answer) } }
                    }) { Text(answer.label) }
                }
            }
        }
    }
}

/** The session after this one, and its pace. */
@Composable
private fun NextSessionCard(plan: PlanEnrollment, logs: List<PlanSessionLog>) {
    val tz = UtcOffsetAt.device
    val today = LocalDays.epochDay(currentTimeMillis(), tz)
    val day = ActivePlan(plan, logs).nextDay(today, tz)
    TitledCard("Next session", spacing = 8.dp) {
        Text(planPositionText(plan.plan, plan.state, plan.days).orEmpty(), style = MaterialTheme.typography.bodyLarge)
        if (day != null) MutedText("Planned ${sessionDayText(day, today)}.")
        PlanPaceStepper(plan)
    }
}

/** The seconds between calls of the next session, for a player who knows better than the plan. */
@Composable
internal fun PlanPaceStepper(plan: PlanEnrollment) {
    val scope = rememberCoroutineScope()
    val range = plan.plan.paceTenths
    ValueStepper(
        label = "Time between calls",
        value = plan.state.paceTenths,
        range = range,
        step = 1,
        common = range.toList(),
        text = ::paceText,
        onChange = { pace -> scope.launch { planChange { it.setPace(plan.id, pace) } } }
    )
}

@Composable
private fun SessionFigures(run: PlanRun, result: PlanResult) {
    val titles = run.played.nextSession?.blocks.orEmpty().map { it.title }
    val speeds = result.drills.mapNotNull { it.extras.speed?.takeIf(MovementSpeedSummary::hasData) }
    val moves = speeds.sumOf { it.moves }
    TitledCard("Your drills") {
        StatRow(
            listOfNotNull(
                "${result.drills.sumOf { it.totalReps }}" to "Reps",
                SessionMetrics.formatDuration(result.drills.sumOf { it.extras.activeSeconds }) to "Active time",
                if (moves == 0) null
                else formatSpeed((speeds.sumOf { it.averageMs.toDouble() * it.moves } / moves).toFloat()) to "Average speed (est.)"
            )
        )
        FactRows(
            result.drills.mapIndexed { index, drill ->
                val speed = drill.extras.speed?.takeIf { it.hasData }?.let { ", ${formatSpeed(it.averageMs)}" }.orEmpty()
                titles.getOrNull(index).orEmpty() to "${counted(drill.totalReps, "rep")}$speed"
            }
        )
        CardNote("The session is one entry in your training history, with each drill inside.")
    }
}

/** Runs a change to the player's plan; one that can't be saved is only logged, and the screen keeps showing the truth. */
internal suspend fun planChange(change: suspend (TrainingPlanRepository) -> Unit): Boolean {
    val plans = DatabaseProvider.repository?.plans ?: return false
    return runCatching { change(plans) }
        .onFailure { logWarning("TrainingPlan", "Unable to change the training plan: ${it.message}") }
        .isSuccess
}
