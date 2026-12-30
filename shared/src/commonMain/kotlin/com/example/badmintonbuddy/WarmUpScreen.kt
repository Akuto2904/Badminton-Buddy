package com.example.badmintonbuddy

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel

/** Guided warm-up and cool-down, opened from Train. A training plan has the same two in [PlanRoutineScreen]. */
@Composable
fun WarmUpScreen(
    onBack: () -> Unit,
    viewModel: WarmUpViewModel = viewModel(key = "warm-up") { WarmUpViewModel() }
) {
    RoutineScreen(
        viewModel,
        above = listOf(
            { ScreenHeader(WARM_UP_DESTINATION, onBack) },
            { ChoiceRow(RoutinePhase.entries.map { it to it.label }, viewModel.phase, viewModel::selectPhase) }
        )
    )
}

/**
 * A routine to follow along: [above], then its exercises. One button starts it, and the timer's controls stay
 * at the bottom of the screen while it runs, with [below] under them. The exercise being done opens and scrolls
 * into view by itself.
 */
@Composable
internal fun RoutineScreen(viewModel: WarmUpViewModel, above: List<@Composable () -> Unit>, below: (@Composable () -> Unit)? = null) {
    // Paused rather than stopped, so looking at another tab doesn't lose the place in the routine.
    DisposableEffect(Unit) { onDispose { viewModel.pause() } }
    val routine = viewModel.routine
    val listState = rememberLazyListState()
    LaunchedEffect(viewModel.timer.exerciseId) {
        val index = routine.exercises.indexOfFirst { it.id == viewModel.timer.exerciseId }
        if (index >= 0) listState.animateScrollToItem(above.size + 1 + index)
    }
    if (viewModel.timer.isRunning) KeepScreenOn()

    Scaffold(
        bottomBar = {
            Column {
                RoutineBar(viewModel)
                below?.invoke()
            }
        }
    ) { innerPadding ->
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize().padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            above.forEach { part -> item { part() } }
            item {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        routine.title,
                        Modifier.semantics { heading() },
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    MutedText(routine.summary)
                    LabelledSwitch("Go straight on to the next exercise", null, viewModel.autoAdvance) { viewModel.toggleAutoAdvance() }
                }
            }
            itemsIndexed(routine.exercises, key = { _, exercise -> exercise.id }) { index, exercise ->
                ExpandableCard(
                    title = "${index + 1}. ${exercise.name}",
                    summary = "${exercise.prescription} • ${ExerciseTimerRules.format(exercise.timerSeconds)}",
                    active = exercise.id == viewModel.timer.exerciseId
                ) {
                    Text("Focus: ${exercise.focus}", style = MaterialTheme.typography.labelLarge)
                    exercise.cues.forEach { BulletText(it) }
                    if (exercise.id != viewModel.timer.exerciseId) {
                        OutlinedButton(onClick = { viewModel.start(exercise) }) { Text("Start here") }
                    }
                }
            }
        }
    }
}

/** "Start warm-up" before the routine begins; the current exercise with its time and controls after that. */
@Composable
private fun RoutineBar(viewModel: WarmUpViewModel) {
    val routine = viewModel.routine
    val current = viewModel.current
    if (current == null) {
        Button(
            onClick = { viewModel.start(routine.exercises.first()) },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp).heightIn(min = 60.dp),
            shape = RoundedCornerShape(16.dp)
        ) {
            Icon(Icons.Default.PlayArrow, contentDescription = null)
            Column(Modifier.padding(start = 10.dp)) {
                Text("Start ${routine.phase.label.lowercase()}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(
                    "${routine.exercises.size} exercises, about ${(routine.totalSeconds + 59) / 60} min",
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
        return
    }
    val timer = viewModel.timer
    val next = viewModel.next
    Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(current.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    MutedText(next?.let { "Next: ${it.name}" } ?: "Last one", style = MaterialTheme.typography.bodySmall)
                }
                Text(
                    if (timer.isFinished) "Done" else ExerciseTimerRules.format(timer.remainingSeconds),
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold
                )
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                when {
                    timer.isFinished -> Button(onClick = { viewModel.start(current) }) { Text("Repeat") }
                    timer.isRunning -> Button(onClick = viewModel::pause) { Text("Pause") }
                    else -> Button(onClick = viewModel::resume) { Text("Resume") }
                }
                next?.let { OutlinedButton(onClick = { viewModel.start(it) }) { Text("Next") } }
                OutlinedButton(onClick = viewModel::stopTimer) { Text("Stop") }
            }
        }
    }
}
